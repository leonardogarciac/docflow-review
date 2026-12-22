# Diseño técnico del primer corte vertical

> **Estado:** borrador para revisión.

## 1. Alcance y base

Diseño de cómo se cumple la especificación funcional aprobada, [`docs/spec/first-vertical-slice.md`](../spec/first-vertical-slice.md). No la reabre: los `RF-nn`, `D-n` y las operaciones `O-n` citados son los suyos.

Base cerrada: Java 25 (solo este proyecto), Spring Boot 4.2.x, Maven con wrapper, monolito modular, datos sintéticos, sin organizaciones ni autenticación. Toda dependencia nueva se justifica frente a no añadirla (sección 5).

## 2. Visión general

Una aplicación, **una sola instancia**, y una base de datos PostgreSQL que guarda documentos, ficheros originales, problemas y auditoría.

Paquetes bajo `dev.lgc.docflow`:

| Paquete | Contenido |
|---|---|
| `api` | Controladores, representaciones y errores (O-1 a O-8). |
| `document` | Estados, transiciones, casos de uso (subida, reintento, decisión, consultas) y recuperación al arrancar. |
| `extraction` | Interfaz `Extractor`, extractor simulado y registro de escenarios. |
| `validation` | Fechas, importes, campos obligatorios y reglas de duplicado. Sin dependencias de web ni de persistencia. |
| `persistence` | SQL y transacciones. |

## 3. Modelo de datos

| Tabla | Columnas principales | Restricciones |
|---|---|---|
| `document` | `id` uuid, `arrival_seq` bigint identidad, `received_at` timestamptz, `status`, `version`, `content_hash` bytea, `file_name`, `content_type`, `size_bytes`, `attempts_started`, `attempts_failed`, `extraction` jsonb, `issuer_tax_id_norm`, `invoice_number`, `total` numeric, `decision_outcome`, `decision_reason`, `decided_at` | PK `id`; **única** `content_hash`; índices por (`status`, `received_at`, `arrival_seq`) y por (`issuer_tax_id_norm`, `invoice_number`) |
| `document_file` | `document_id`, `content` bytea | PK y FK a `document` |
| `document_issue` | `document_id`, `position`, `code`, `field`, `related_document_id` | PK (`document_id`, `position`); FK a `document` |
| `audit_entry` | `seq` bigint identidad, `document_id`, `type` (`TRANSITION` o `ATTEMPT`), `at`, `actor`, `event`, `from_status`, `to_status`, `reason`, `reason_original_length`, `data` jsonb | PK `seq`; FK a `document`; la aplicación solo inserta y lee |

`extraction` sigue el esquema de `expected.json` sin `expectedIssues`, con importes como cadenas. `data` lleva lo propio de cada entrada: fichero (T-01), número de intento, causa del fallo, problemas (T-03, T-04, T-09, T-10) o acción intentada.

## 4. Decisiones de diseño

### DD-1 Monolito modular por paquetes

- **Decisión:** un solo módulo Maven con los paquetes de la sección 2. `validation` y `extraction` no conocen la web ni la persistencia.
- **Alternativas:** módulos Maven separados; Spring Modulith o ArchUnit para imponer los límites.
- **Motivo:** el corte es pequeño; la visibilidad de paquete basta y no añade dependencias ni construcción.
- **Cubre:** RF-12, RF-13 (extractor tras una interfaz), RF-19 (validación aislada y comprobable).

### DD-2 PostgreSQL como almacén único

- **Decisión:** PostgreSQL, con aislamiento READ COMMITTED y confirmación síncrona (valores por defecto).
- **Alternativas:** H2 en fichero (sin servidor, pero confirma a disco en diferido por defecto y sus bloqueos difieren de los de un servidor); SQLite (un solo escritor y biblioteca nativa); ficheros JSON (sin transacciones).
- **Motivo:** documento, fichero, problemas y auditoría deben confirmarse juntos, sobrevivir a caídas y soportar escrituras simultáneas. Coste asumido y confirmado por la persona: hace falta un servidor para arrancar y Docker para los tests de integración.
- **Cubre:** RF-64, RF-65, RF-66, RF-67, RF-72, RF-73.

### DD-3 Acceso con Spring JDBC y esquema con Flyway

- **Decisión:** `JdbcClient` con SQL explícito, `TransactionTemplate` para delimitar transacciones y migraciones Flyway.
- **Alternativas:** Spring Data JPA (la caché de entidades y el volcado diferido ocultan cuándo se escribe, y aquí importa); `schema.sql` en lugar de Flyway (sin dependencia, pero no sabe alterar un esquema que ya tiene datos).
- **Motivo:** las actualizaciones condicionales y los bloqueos de DD-10 y DD-11 quedan a la vista; los datos sobreviven a los reinicios, así que el esquema necesita versiones.
- **Cubre:** RF-64, RF-65.

### DD-4 Modelo relacional con extracción en JSON

- **Decisión:** el modelo de la sección 3. La extracción va en una columna `jsonb`; solo lo que se consulta (estado, orden, clave de duplicado) tiene columna propia. Estado y transiciones se validan en `document` según la tabla 4.1 de la especificación.
- **Alternativas:** tablas normalizadas para emisor, cliente y líneas; librería de máquina de estados.
- **Motivo:** la extracción se lee y escribe entera; las transiciones son pocas y caben en un `enum`.
- **Cubre:** RF-10, RF-11, RF-59, RF-65, RF-74.

### DD-5 El fichero original se guarda en la base de datos

- **Decisión:** `document_file.content` (`bytea`), insertado en la misma transacción que crea el documento. Se guardan el nombre original y el tipo detectado; O-8 devuelve los bytes con ese tipo y el nombre codificado en `Content-Disposition`. Si la parte no trae nombre, se guarda la cadena vacía y O-8 no declara nombre; un carácter nulo en el nombre se guarda como U+FFFD.
- **Alternativas:** sistema de ficheros local; almacenamiento de objetos. Para un nombre ausente o con carácter nulo, rechazar la subida.
- **Motivo:** con un máximo de 10 MB, evita documentos sin fichero y ficheros huérfanos tras un fallo a medias, y hay una sola cosa que copiar. Coste: la base de datos crece con los ficheros. La tabla aparte evita cargar el contenido en los listados. El nombre no es causa de rechazo en la especificación.
- **Cubre:** RF-65, RF-67, RF-69.

### DD-6 Contenido idéntico: SHA-256 con restricción única

- **Decisión:** se calcula el SHA-256 de los bytes recibidos y se inserta con `ON CONFLICT (content_hash) DO NOTHING`. Si no inserta, se devuelve el documento existente (`200`, `alreadyExisted: true`) sin escribir nada, en cualquier estado. La respuesta se compone según DD-9, que fija la de un documento que sigue en curso (D75).
- **Alternativas:** consultar antes de insertar (dos subidas simultáneas crearían dos); comparar los bytes (no admite restricción única sobre 10 MB); bloqueo en memoria (no sobrevive al reinicio ni protege solo).
- **Motivo:** la base de datos garantiza la unicidad también con subidas simultáneas y tras reiniciar; una colisión de SHA-256 es despreciable como criterio de «idéntico byte a byte».
- **Cubre:** RF-06, RF-07, RF-66, RF-72, RF-80 (D5, D16, D26, D59, D75).

### DD-7 Identificadores UUID v4 y orden de llegada aparte

- **Decisión:** `UUID.randomUUID()`, expuesto como texto. El orden de llegada es (`received_at`, `arrival_seq`). Un identificador con otro formato se trata como inexistente (`DOCUMENT_NOT_FOUND`).
- **Alternativas:** secuencia numérica (adivinable e invita a depender de ella); UUID v7 o ULID (Java 25 no los genera: código propio o dependencia).
- **Motivo:** opaco, sin dependencias; `arrival_seq` desempata instantes iguales y da orden estable a la paginación.
- **Cubre:** RF-01, RF-45, RF-48, RF-57, RF-76.

### DD-8 Subida y reintento en tres transacciones, síncronos

- **Decisión:** (T1) documento en RECIBIDO, fichero y auditoría T-01; (T2) paso a EXTRAYENDO e incremento de `attempts_started`; extracción fuera de transacción; (T3) resultado, problemas, estado final y auditoría. El reintento (O-7) repite T2 y T3 sobre el fichero guardado. Un fallo del extractor, incluida una excepción inesperada suya (D77), incrementa `attempts_failed` y lleva a ERROR_EXTRACCION. T2 es condicional sobre el estado de partida (RECIBIDO en la subida; ERROR_EXTRACCION con `attempts_failed < 3` en el reintento), y T3 sobre EXTRAYENDO con la `version` que dejó T2. Si la T2 de O-7 no actualiza ninguna fila (otro reintento o un rechazo T-12 se adelantó), se relee y se reevalúa desde el principio: si ya no se admite, `409` `EXTRACTION_NOT_FAILED` o `EXTRACTION_ATTEMPTS_EXHAUSTED`, con el intento auditado (DD-12). Si no actualiza la T2 de la subida o una T3, no se escribe nada (ni estado, ni problemas, ni auditoría) y se responde con el documento (DD-9).
- **Alternativas:** una sola transacción (tras un reinicio no quedaría ningún documento en curso, y D38, D42 y D46 quedarían sin efecto); cola asíncrona (contra D9). Tras un fallo interno, dejar el documento en curso hasta reiniciar o deshacer su creación.
- **Motivo:** cada paso confirmado sobrevive a una caída y la recuperación (DD-13) lo encuentra.
- **Fallo interno sin reinicio** (p. ej. falla T3): la petición que dejó el documento en curso lo pasa a ERROR_EXTRACCION, sin contar intento y con su auditoría (actor «sistema», evento «fallo interno»), condicionado al estado y la `version` que ella dejó, y responde `INTERNAL_ERROR`. Si tampoco puede escribirlo, lo hace la recuperación al arrancar (DD-13). Son las transiciones T-14 y T-15 (D71).
- **Cubre:** RF-01, RF-08, RF-09, RF-14, RF-16, RF-17, RF-35, RF-36, RF-67, RF-70, RF-80.

### DD-9 Los estados en curso no se muestran

- **Decisión:** los listados (O-3, O-4) no muestran documentos en RECIBIDO ni EXTRAYENDO. Toda respuesta que devuelve un documento (O-1, O-2, O-7) se compone en una sola instantánea (DD-17); si en ella está en curso, se descarta y se repite cada pocos milisegundos, sin transacción abierta entre lecturas, hasta que salga de ese estado. Las decisiones y reintentos sobre un documento en curso no esperan: responden `409`.
- **Respuesta de O-3 con `status=RECIBIDO` o `EXTRAYENDO`:** `200` con lista vacía: son estados válidos del listado, aunque no observables en este corte. En la cola (O-4) son ajenos y dan `400` (D62).
- **Alternativas:** devolver el estado en curso (contra D9 y RF-09); bloqueo en memoria por contenido (más estado que mantener y liberar); `400` en O-3 para esos dos estados.
- **Motivo:** la extracción simulada es inmediata; la espera es corta y todas las subidas simultáneas reciben el mismo documento ya procesado. La espera tiene un tope configurable, que solo se alcanza si un fallo interno impide también sacar el documento de en curso (DD-8); al alcanzarlo, `INTERNAL_ERROR`.
- **Cubre:** RF-09, RF-43, RF-72, RF-80 (D75).

### DD-10 Duplicados serializados por emisor y número

- **Decisión:** al empezar T3, si hay NIF normalizado (solo letras y dígitos, en mayúsculas) y número de factura, se toma `pg_advisory_xact_lock` sobre un hash de ambos; después se buscan los documentos en LISTO_PARA_REVISAR, NECESITA_REVISION o APROBADO, distintos del propio, con ese NIF y ese número exacto. El total se compara como número. Total igual da `DUPLICATE_OF`; total distinto, o ausente en alguno de los dos o en ambos, `POSSIBLE_DUPLICATE_OF` (D63). Si hay coincidencias de ambas clases se registran los dos códigos (D64), cada uno enlazado con el más antiguo de su grupo según DD-7. Sirve igual para el reintento (D18). La marca es un problema más: el documento queda en NECESITA_REVISION y O-5 y O-6 lo deciden como a cualquier otro (DD-11), sin regla propia para duplicados.
- **Alternativas:** aislamiento SERIALIZABLE con reintentos; restricción única (imposible: los duplicados deben crearse); bloqueo en memoria (no queda ligado a la confirmación). Sin total, no marcar; con las dos clases de coincidencia, un solo código.
- **Motivo:** el bloqueo dura hasta la confirmación, así que la segunda factura ve a la primera ya confirmada.
- **Cubre:** RF-17, RF-37, RF-38, RF-39, RF-40, RF-41, RF-42, RF-73 (D14, D15, D26, D37).

### DD-11 Decisiones simultáneas con control optimista

- **Decisión:** O-5 y O-6 leen estado y `version`, comprueban existencia, estado y cuerpo en ese orden (D48) y aplican `UPDATE … WHERE id = ? AND version = ?` junto con la auditoría. Si no actualiza ninguna fila, se relee: si el documento ya está decidido, `DECISION_CONFLICT` e intento auditado; en otro caso se reevalúa desde el principio. Lo mismo si la `version` cambia antes de auditar un rechazo (DD-12), sea cual sea el defecto del cuerpo (D74). Excepción (D73): si el estado leído ya no admitía la decisión, se mantiene su `409` y se audita el intento, sin reevaluar. Si al leer ya estaba decidido, `DOCUMENT_ALREADY_DECIDED`. Toda transición incrementa `version`.
- **Alternativas:** `SELECT … FOR UPDATE` (no distingue la decisión simultánea de la posterior); bloqueo en memoria.
- **Motivo:** la primera confirmada gana (D27) y la segunda recibe el código de conflicto simultáneo. «Simultáneas» significa que ambas leyeron el documento antes de confirmarse ninguna.
- **Cubre:** RF-42, RF-46, RF-49, RF-50, RF-52, RF-55, RF-56, RF-58.

### DD-12 Auditoría atómica y solo de inserción

- **Decisión:** toda transición escribe estado y entrada en la misma transacción, desde una única operación de `persistence`. Un intento rechazado inserta una entrada `ATTEMPT` con el estado actual en su propia transacción, antes de responder; esta bloquea primero la fila del documento (`SELECT … FOR UPDATE`) y, si su `version` ya no es la leída, no inserta y la petición se reevalúa (DD-8, DD-11, con su excepción). El instante de toda entrada se toma con la fila ya bloqueada. Si falla, la respuesta es un error interno y nada cambia. El historial se ordena por (`at`, `seq`). No hay operación que modifique ni borre entradas.
- **Texto del motivo del revisor:** se recortan los espacios (`strip`) y la longitud se cuenta en puntos de código Unicode. En una decisión aceptada se guarda recortado de espacios. En un intento rechazado se guarda el recibido; si supera 500, sus primeros 500 y la longitud original. Con un cuerpo de más de 16 384 bytes, la entrada del intento rechazado no lleva motivo ni longitud y anota en `data` que se superó el límite (D68). El carácter nulo, que PostgreSQL no admite, se guarda como U+FFFD.
- **Alternativas:** disparadores en la base de datos; eventos de aplicación asíncronos (pueden perder entradas). Para la longitud, contar unidades UTF-16 (un emoji contaría dos) o grafemas (dependen de la versión de Unicode). Para el carácter nulo, rechazar la petición o suprimirlo (cambia la longitud).
- **Motivo de la elección:** una sola vía de escritura hace comprobable que no haya estado sin registro ni al revés. El punto de código es una medida estable de «carácter», y sustituir el nulo conserva la longitud sin añadir un rechazo que la especificación no prevé.
- **Cubre:** RF-51, RF-53, RF-54, RF-59, RF-60, RF-61, RF-62, RF-63, RF-64.

### DD-13 Recuperación al arrancar, antes de aceptar peticiones

- **Decisión:** tras las migraciones y antes de que el servidor web escuche, cada documento en RECIBIDO o EXTRAYENDO pasa a ERROR_EXTRACCION (T-13, T-11), con su auditoría y sin incrementar `attempts_failed`. Cada cambio es condicional sobre el estado y la `version` leídos: si no actualiza ninguna fila, porque ya hay un resultado, no escribe estado ni auditoría. Se hace en la inicialización del contexto, no en un `ApplicationRunner`.
- **Alternativas:** `ApplicationRunner` (se ejecuta con el servidor ya abierto y podría dar por interrumpida una subida nueva); tarea periódica.
- **Motivo:** con una sola instancia, todo documento en curso al arrancar está interrumpido. Arrancar una segunda instancia contra la misma base de datos no está soportado en este corte. Si ocurre por accidente (la recuperación se ejecuta antes de que falle el puerto), puede dar por interrumpida una extracción viva, pero las condiciones de T2 y T3 (DD-8) impiden que la primera sobrescriba ese resultado y el historial queda coherente.
- **Cubre:** RF-71, RF-16, RF-70 (D38, D42, D46).

### DD-14 Validación del fichero

- **Decisión:** por este orden y antes de T1: parte `file` presente, no vacía, hasta 10 485 760 bytes (D66) y tipo PDF, PNG o JPEG por la firma inicial de los bytes (no por la extensión ni el `Content-Type`). Los rechazos solo se registran en el log. La legibilidad estructural la comprueba el extractor simulado antes de consultar el registro: PDFBox abre el PDF y exige al menos una página (uno protegido con contraseña no es legible); `ImageIO` (JDK) decodifica la imagen completa; en JPEG, con `ImageReader.readRaster`, porque `ImageIO.read` rechaza los CMYK, que son válidos. Una imagen es ilegible ante cualquier aviso del lector, aunque entregue la imagen; un PDF es legible si tiene al menos una página, aunque PDFBox lo haya reparado. Se prueban un JPEG CMYK (legible), un JPEG y un PNG truncados (ilegibles), un PDF truncado (legible solo si conserva alguna página), un PDF dañado que PDFBox repara (legible) y uno con contraseña.
- **Alternativas:** Apache Tika (mucho más de lo necesario para tres firmas); comprobar el PDF solo por cabecera y `%%EOF` (acepta ficheros corruptos); 10 000 000 bytes; tratar igual imágenes y PDF ante avisos o reparación.
- **Motivo:** PDFBox es la única pieza que el JDK no cubre. Una imagen con avisos puede haber perdido contenido; un PDF con defectos menores suele abrirse entero.
- **Cubre:** RF-01, RF-02, RF-03, RF-04, RF-05, RF-75 (D20, D23, D24, D41).

### DD-15 Extractor simulado y registro de escenarios

- **Decisión:** `Extractor.extract(contenido, intento)` devuelve un fallo con su causa o una extracción con los campos, el texto de la fecha tal como está impresa, el orden día/mes que el documento declare para ella (p. ej. «dd/mm/aaaa»; `null` si no declara ninguno), los campos ilegibles y la marca de ilegible. El registro es un recurso JSON indexado por SHA-256: los 20 casos del golden dataset, extracción parcial, fecha de emisión imposible, fallo total y fallo en el primer intento, más dos escenarios para los códigos sin caso. La extracción parcial trae `issuer.name` y `subtotal` a `null` (`MISSING_FIELD` en ambos). En uno de los dos añadidos, las líneas menos el descuento no dan el subtotal impreso, con IVA y total correctos sobre este (solo `SUBTOTAL_MISMATCH`); en el otro, el importe de una línea no es cantidad por precio, con subtotal, IVA y total coherentes con lo impreso (solo `LINE_AMOUNT_MISMATCH`). Para probar por la API el duplicado sin total (RF-38, D63), tres ficheros comparten emisor y número: uno completo y dos con `total` a `null`; subiendo dos de ellos sobre datos vacíos, el total falta en el nuevo, en el existente o en ambos. Para RF-18, dos escenarios más: una línea sin `quantity` (`MISSING_FIELD` `lines[0].quantity`) y `discountAmount` a `null` (`MISSING_FIELD` `discountAmount`). Cada escenario usa una clave de emisor y número propia, salvo esos tres, los casos de duplicado del golden dataset y el de fallo en el primer intento, que en el reintento devuelve el emisor, número y total de `clean-21`. Lo no registrado y legible devuelve una factura genérica limpia, sintética, con fecha pasada y una clave de emisor y número que no usa ningún caso. Los PDF o PNG de los escenarios son ficheros versionados, distintos byte a byte, en los recursos de test. Los datos del registro se escriben aparte de `expected.json`, y un test comprueba que coinciden.
- **Alternativas:** reconocer por nombre de fichero (contra D11); leer el texto del PDF (sería extracción real); que la aplicación lea el golden dataset de los recursos de test (no están en el artefacto).
- **Motivo:** determinista, sustituible por el extractor real y sin dependencias de test en producción. El número de intento es `attempts_started`.
- **Cubre:** RF-12, RF-13, RF-16, RF-17, RF-18, RF-24, RF-38, RF-75, RF-79 (D11, D34, D35, D56).

### DD-16 Validaciones como funciones puras

- **Decisión:** `validation` recibe la extracción y la fecha actual y devuelve la fecha de emisión convertida (o `null`) y **todos** los problemas en orden fijo; `document` guarda esa fecha como `issueDate` de la extracción. Los duplicados los añade DD-10.
  - Importes con `BigDecimal`, comparados por valor; redondeo `HALF_UP` a 2 decimales. Cada regla aritmética se ejecuta solo si tiene todos sus operandos; con `lines` vacía faltan las líneas y no se comprueba el subtotal.
  - Línea: `lines[n].amount` es el campo de `LINE_AMOUNT_MISMATCH`. Subtotal: líneas menos descuento contra el impreso. IVA y total: siempre sobre el subtotal impreso.
  - Fecha: se convierte solo si es ISO, lleva el mes en letras, el documento declara el orden día/mes (DD-15) o solo admite una lectura; si, sin nada de eso, admite dos fechas distintas, `AMBIGUOUS_DATE` y `issueDate` a `null`, sin `MISSING_ISSUE_DATE`. Texto que en ninguna lectura admitida es un día existente (p. ej. 31/02/2026): `INVALID_ISSUE_DATE` e `issueDate` a `null`, sin `MISSING_ISSUE_DATE` ni `MISSING_FIELD` por la fecha (D67).
  - Ausencias: en factura y rectificativa, el código propio o `MISSING_FIELD` por cada campo obligatorio, de cabecera o de línea. `UNSUPPORTED_CURRENCY` solo se juzga con la divisa presente (D70). Con ticket o desconocido, `NOT_AN_INVOICE` y ningún problema de ausencia. Con `ILLEGIBLE`, ninguno por los campos ilegibles ni por el descuento.
- **Alternativas:** Bean Validation (no expresa bien los cruces ni las supresiones); motor de reglas. Tratar la fecha imposible como ausente o ilegible.
- **Motivo:** se comprueban contra el golden dataset sin arrancar la aplicación.
- **Cubre:** RF-10, RF-11, RF-18, RF-19, RF-20, RF-21, RF-22, RF-23, RF-24, RF-25, RF-26, RF-27, RF-28, RF-29, RF-30, RF-31, RF-32, RF-33, RF-34, RF-35, RF-36, RF-77, RF-78, RF-79.

### DD-17 Capa de API

- **Decisión:**
  - En O-5 y O-6 el cuerpo se interpreta como JSON, tal como llega y sea cual sea el `Content-Type`, **después** de comprobar documento y estado (D48): si el estado no admite la decisión, `409` venga como venga. Si la admite, cuerpo vacío, objeto sin `reason` o con `"reason": null` equivalen a sin motivo; JSON no interpretable, un cuerpo que no sea un objeto (`[]`, `"x"`, `null`), un `reason` de otro tipo o un cuerpo de más de 16 KB (16 384 bytes) son `400` `INVALID_REQUEST` (auditado). Por encima del límite es `INVALID_REQUEST` también cuando el motivo es demasiado largo (no `REASON_REQUIRED`), y el intento, sea la respuesta `400` o `409`, se audita sin motivo ni longitud, anotando que se superó el límite (DD-12, D68).
  - En O-1: si el `Content-Type` no es `multipart/form-data` (incluida una petición sin cuerpo) o no se obtiene ninguna parte `file`, `FILE_MISSING`; si se supera un límite de tamaño, `FILE_TOO_LARGE`; cualquier otro fallo al analizar el multipart (truncado, cabeceras mal formadas, demasiadas partes), `INVALID_REQUEST`. Una parte `file` sin nombre de fichero es válida (DD-5).
  - `status`, `limit` y `offset` se reciben como texto y se validan a mano; un `limit` numérico mayor de 100, por grande que sea, se recorta, y un `offset` numérico que desborde el entero de 64 bits se trata como su máximo (lista vacía). La cola rechaza con `400` los `status` existentes ajenos a ella (D62).
  - O-2 y O-3 devuelven los documentos en ERROR_EXTRACCION como los demás, y O-3 los filtra por `status`.
  - El detalle (O-2) se compone del documento (estado, extracción y decisión), sus `document_issue` por `position`, con `relatedDocumentId`, y sus `audit_entry` por (`at`, `seq`), leídos en una misma transacción de solo lectura REPEATABLE READ para que estado e historial concuerden. La cola y el listado se leen igual.
  - Todo error responde `{"code","message"}`, en español, con el catálogo de la sección 5.3 de la especificación, incluidos `500` `INTERNAL_ERROR`, `404` `ROUTE_NOT_FOUND` y `405` `METHOD_NOT_ALLOWED` (D65).
  - La cola y el listado devuelven los resúmenes con los campos de RF-44.
  - En las rutas de la aplicación se responde siempre en JSON, **ignorando `Accept`**, también en los errores (las de Actuator no siguen esta regla: su mapeo sigue negociando y, ante un `Accept` incompatible, responde `400` `INVALID_REQUEST`): una subida con `Accept: application/xml` crea el documento y devuelve `201` en JSON. Negociar el formato daría un `406` sin `code` ni `message` (contra RF-68) con el documento ya creado.
  - Techo de lectura tras un rechazo: `server.tomcat.max-swallow-size=32MB` (33 554 432 bytes). Es lo que el servidor lee y descarta del cuerpo que queda por leer cuando ya ha respondido. Por debajo, el cliente termina de enviar y recibe la respuesta; por encima, el servidor cierra la conexión y el cliente puede ver el corte en lugar del `413`. No es ilimitado porque obligaría a leer peticiones de cualquier tamaño, con un hilo ocupado mientras el cliente siga enviando. El ajuste es del conector: vale para todas las rutas.
- **Pruebas obligatorias de la implementación**, contra el servidor real (no MockMvc); los ajustes de Tomcat y Spring que hagan falta para superarlas se fijan al implementar:
  - O-5 y O-6 con `application/x-www-form-urlencoded`: un JSON válido se acepta y `reason=x` da `INVALID_REQUEST`.
  - O-5 y O-6 con un multipart defectuoso: `409` o `INVALID_REQUEST` según el estado, con el intento auditado.
  - O-1: cada caso de `FILE_MISSING` e `INVALID_REQUEST` anterior.
  - O-1: un fichero de 10 485 760 bytes se acepta, también en una parte sin nombre; con 10 485 761, y con uno mucho mayor (30 MB), el cliente recibe `413` `FILE_TOO_LARGE`, sin corte de conexión; con una petición de 200 MB, el servidor cierra la conexión sin leerla entera.
  - O-1: un nombre de fichero de 250 caracteres acentuados se acepta si el PDF es válido.
  - O-5 y O-6 con un cuerpo muy superior a 16 KB: el cliente recibe `409` o `400` según el estado, sin corte de conexión, y el intento queda auditado sin motivo ni longitud, con la anotación de límite superado.
  - Fallo interno provocado, ruta inexistente y método no admitido: su código de D65.
  - Con un `Accept` incompatible o no interpretable: la subida responde `201` en JSON y cada error, en JSON con su código y mensaje.
- **Alternativas:** enlace y validación automáticos de Spring (rompen el orden de D48 y dan cuerpos de error sin código); fijar aquí cada ajuste del contenedor (no se puede verificar sin ejecutarlo); ante un `Accept` incompatible, rechazar antes de crear el documento (obliga a fijar un código y un formato para ese error); para el techo de lectura, el valor por defecto de 2 MB (corta la conexión con ficheros poco mayores que el límite) o sin límite (`-1`); para el cuerpo, 1 MB, sin límite o contarlo sin retenerlo.
- **Motivo:** el orden de comprobaciones y los códigos son parte del contrato. El motivo más largo admitido, de 500 caracteres, cabe de sobra en 16 KB, y el límite acota el abuso.
- **Cubre:** RF-01, RF-15, RF-43, RF-44, RF-45, RF-46, RF-47, RF-48, RF-51, RF-53, RF-54, RF-55, RF-56, RF-57, RF-62, RF-68, RF-74, RF-76.

### DD-18 Reloj inyectado

- **Decisión:** un `java.time.Clock` para todos los instantes (UTC) y la propiedad `docflow.time-zone`, `Europe/Madrid` por defecto, para calcular el día actual.
- **Alternativas:** `LocalDate.now()` directo; zona del sistema operativo.
- **Motivo:** los tests fijan el reloj (D47) y el resultado no depende de la máquina.
- **Cubre:** RF-25.

### DD-19 Pruebas contra PostgreSQL real

- **Decisión:** tests unitarios sin contexto para `validation` y `extraction`; tests de API e integración con Testcontainers (requieren Docker). El de RF-17 sube antes `clean-21` y exige que el reintento (DD-15) quede con `DUPLICATE_OF` hacia él. Por la API, con los escenarios de DD-15, se prueban el duplicado sin total en sus tres variantes (`POSSIBLE_DUPLICATE_OF` y no `DUPLICATE_OF`), la línea sin cantidad y el descuento a `null`. El de fallo interno (DD-8) hace fallar una sola vez la escritura del resultado (T3) y comprueba la respuesta `INTERNAL_ERROR`, el documento en ERROR_EXTRACCION, `attempts_failed` sin incrementar y la entrada de auditoría (actor «sistema», evento «fallo interno»). Los de reinicio cierran el contexto y abren otro sobre la misma base de datos; los de concurrencia fuerzan el cruce así: en RF-58, una barrera detiene ambas peticiones entre la lectura y la escritura; cuando la segunda trae un cuerpo no válido (D74), libera primero la válida y la otra solo tras su confirmación; en RF-72, antes del `INSERT` de T1; en RF-73, la primera se detiene tras buscar duplicados, con el bloqueo consultivo tomado, y el test la libera cuando `pg_locks` muestra a la segunda esperándolo. El de atomicidad hace fallar la inserción de auditoría. Los de RF-80 añaden el fallo de T2 en la subida y en el reintento, y el fallo doble (tampoco se registra el paso a ERROR_EXTRACCION): subida idéntica y detalle con `INTERNAL_ERROR`, listados sin el documento y paso a error al reiniciar.
- **Alternativas:** H2 en tests (no probaría `ON CONFLICT`, bloqueos consultivos ni `jsonb` como en producción); base de datos compartida instalada a mano.
- **Motivo:** las garantías dependen del motor real.
- **Cubre:** RF-17, RF-18, RF-38, RF-58, RF-64, RF-65, RF-66, RF-67, RF-71, RF-72, RF-73, RF-80.

## 5. Dependencias nuevas

Versiones gestionadas por Spring Boot salvo PDFBox (rama 3.0.x, versión fijada en `pom.xml`).

| Dependencia | Para qué | Frente a no añadirla |
|---|---|---|
| `spring-boot-starter-jdbc` | Acceso y transacciones | JDBC a mano repite gestión de conexiones y transacciones. |
| `org.postgresql:postgresql` | Controlador | Imprescindible con DD-2. |
| `spring-boot-starter-flyway` y `flyway-database-postgresql` | Migraciones | `schema.sql` no evoluciona un esquema con datos. |
| `org.apache.pdfbox:pdfbox` | Legibilidad de PDF | El JDK no lee PDF; una comprobación propia sería frágil. |
| `spring-boot-starter-jdbc-test`, `spring-boot-starter-flyway-test`, `spring-boot-testcontainers` y los módulos PostgreSQL y JUnit de Testcontainers (test) | DD-19 | Sin ellos las garantías de persistencia y concurrencia no se prueban contra el motor real. |

No se añaden JPA, Bean Validation, Tika, librerías de identificadores, máquina de estados ni Modulith. JSON usa la librería que ya trae el starter web.

## 6. Riesgos

| Riesgo | Tratamiento |
|---|---|
| Caída entre T1, T2 y T3 | Recuperación al arrancar (DD-13); el fichero ya está guardado. |
| Fallo interno sin reinicio deja un documento en curso | Paso a ERROR_EXTRACCION sin contar intento (DD-8). |
| Subidas o decisiones simultáneas | Restricción única (DD-6), bloqueo consultivo (DD-10), versión (DD-11). |
| Pérdida de la base de datos | Las copias de seguridad quedan fuera de este corte; los datos son sintéticos. |
| Imagen pequeña con dimensiones enormes agota la memoria al decodificarla | Aceptado en este corte: datos sintéticos y sin exposición pública. |
| Arranque local | La aplicación y sus tests pasan a necesitar PostgreSQL (`spring.datasource.*`) y Docker respectivamente; se documenta al implementar. |

## 7. Cobertura de requisitos

| Requisito | Decisión |
|---|---|
| RF-01 | DD-7, DD-8, DD-14, DD-17 |
| RF-02 | DD-14 |
| RF-03 | DD-14 |
| RF-04 | DD-14 |
| RF-05 | DD-14 |
| RF-06 | DD-6 |
| RF-07 | DD-6 |
| RF-08 | DD-8 |
| RF-09 | DD-8, DD-9 |
| RF-10 | DD-4, DD-16 |
| RF-11 | DD-4, DD-16 |
| RF-12 | DD-1, DD-15 |
| RF-13 | DD-1, DD-15 |
| RF-14 | DD-8 |
| RF-15 | DD-17 |
| RF-16 | DD-8, DD-13, DD-15 |
| RF-17 | DD-8, DD-10, DD-15, DD-19 |
| RF-18 | DD-15, DD-16, DD-19 |
| RF-19 | DD-1, DD-16 |
| RF-20 | DD-16 |
| RF-21 | DD-16 |
| RF-22 | DD-16 |
| RF-23 | DD-16 |
| RF-24 | DD-15, DD-16 |
| RF-25 | DD-16, DD-18 |
| RF-26 | DD-16 |
| RF-27 | DD-16 |
| RF-28 | DD-16 |
| RF-29 | DD-16 |
| RF-30 | DD-16 |
| RF-31 | DD-16 |
| RF-32 | DD-16 |
| RF-33 | DD-16 |
| RF-34 | DD-16 |
| RF-35 | DD-8, DD-16 |
| RF-36 | DD-8, DD-16 |
| RF-37 | DD-10 |
| RF-38 | DD-10, DD-15, DD-19 |
| RF-39 | DD-10 |
| RF-40 | DD-10 |
| RF-41 | DD-10 |
| RF-42 | DD-10, DD-11 |
| RF-43 | DD-9, DD-17 |
| RF-44 | DD-17 |
| RF-45 | DD-7, DD-17 |
| RF-46 | DD-11, DD-17 |
| RF-47 | DD-17 |
| RF-48 | DD-7, DD-17 |
| RF-49 | DD-11 |
| RF-50 | DD-11 |
| RF-51 | DD-12, DD-17 |
| RF-52 | DD-11 |
| RF-53 | DD-12, DD-17 |
| RF-54 | DD-12, DD-17 |
| RF-55 | DD-11, DD-17 |
| RF-56 | DD-11, DD-17 |
| RF-57 | DD-7, DD-17 |
| RF-58 | DD-11, DD-19 |
| RF-59 | DD-4, DD-12 |
| RF-60 | DD-12 |
| RF-61 | DD-12 |
| RF-62 | DD-12, DD-17 |
| RF-63 | DD-12 |
| RF-64 | DD-2, DD-3, DD-12, DD-19 |
| RF-65 | DD-2, DD-3, DD-4, DD-5, DD-19 |
| RF-66 | DD-2, DD-6, DD-19 |
| RF-67 | DD-2, DD-5, DD-8, DD-19 |
| RF-68 | DD-17 |
| RF-69 | DD-5 |
| RF-70 | DD-8, DD-13 |
| RF-71 | DD-13, DD-19 |
| RF-72 | DD-2, DD-6, DD-9, DD-19 |
| RF-73 | DD-2, DD-10, DD-19 |
| RF-74 | DD-4, DD-17 |
| RF-75 | DD-14, DD-15 |
| RF-76 | DD-7, DD-17 |
| RF-77 | DD-16 |
| RF-78 | DD-16 |
| RF-79 | DD-15, DD-16 |
| RF-80 | DD-6, DD-8, DD-9, DD-19 |

## 8. Preguntas

Resueltas por la persona: PA-34 (D63, DD-10), PA-35 (D64, DD-10), PA-36 (DD-8), PA-37 (D65, DD-17), PA-38 (D66, DD-14), PA-39 (D67, DD-16), PA-40 (DD-9), PA-41 (DD-14), PA-42 (D68, DD-17) y PA-43 (D68, DD-12, DD-17).

### Preguntas abiertas

Ninguna.
