# Especificación del primer corte vertical

> **Estado:** aprobada. **Fecha:** 2026-12-21. Solo documentación: esta especificación no implica código ni elige tecnología.

## 1. Propósito y alcance

Primer corte vertical de DocFlow Review: un documento entra por la API, se extrae con un **extractor simulado determinista** tras una interfaz, aparece en la **cola de revisión** y un revisor lo **aprueba o rechaza** (con motivo según D13).

**Dentro:** subida de un fichero con validación de tipo y tamaño; extracción simulada; descarga del fichero original; validaciones de campos obligatorios, cuadre de importes y duplicados; cola de revisión con detalle; aprobar o rechazar, con motivo obligatorio salvo al aprobar un documento en LISTO_PARA_REVISAR; auditoría de transiciones; persistencia (el documento sobrevive entre la subida y la revisión).

**Fuera:** organizaciones, usuarios, roles, autenticación, extracción real, exportación, archivado, borrado, corrección manual de campos e interfaz web.

### Referencias y convenciones

- La semántica de los problemas y los importes reutiliza **tal cual** las convenciones del golden dataset (`src/test/resources/golden/`, su `README.md` y su `manifest.json`): los códigos de problema exactos, importes y `taxRate` como cadenas decimales con `taxRate` en porcentaje, redondeo HALF_UP al céntimo, descuento restado antes de impuestos, campo ausente a `null`, y fecha ambigua sin asumir locale (`AMBIGUOUS_DATE`). Las únicas adiciones son los códigos `MISSING_FIELD` (D12), `SUBTOTAL_MISMATCH` (D22), `LINE_AMOUNT_MISMATCH` (D43) e `INVALID_ISSUE_DATE` (D67).
- Los requisitos usan las plantillas EARS: *Ubicuo* («El sistema deberá…»), *Evento* («Cuando…»), *Estado* («Mientras…») y *No deseado* («Si…, entonces…»).
- **⏳ Pendiente de PA-nn** marca un requisito cuyo comportamiento depende de una pregunta abierta (sección 8). Mientras no se responda, ese requisito no está cerrado y su test de la sección 7 queda pendiente. La sección 8 indica cuáles están resueltas.
- `ERROR_EXTRACCION` es un **nombre propuesto** para el estado de error de extracción, que el enunciado no nombra.
- **No se elige tecnología.** «Persistencia» es un requisito de supervivencia del documento entre subida y revisión, no una elección de producto. Lo que queda como decisión de diseño posterior está listado en la sección 9.

## 2. Decisiones ya tomadas

No se reabren. Cada una se refleja en los requisitos indicados.

| Id | Decisión | Requisitos |
|---|---|---|
| D1 | Duplicado exacto (mismo emisor, número e importe): se crea el documento y va a revisión marcado como duplicado. | RF-37, RF-42 |
| D2 | Posible duplicado (mismo emisor y número, importe distinto): va a revisión marcado, con enlace al documento en conflicto. | RF-38, RF-41 |
| D3 | Cualquier problema detectado manda el documento a NECESITA_REVISION; LISTO_PARA_REVISAR es solo para extracción limpia. | RF-35, RF-36 |
| D4 | Un documento en NECESITA_REVISION puede aprobarse, con motivo obligatorio registrado en auditoría junto a sus problemas. | RF-50, RF-51 |
| D5 | Subida idempotente por contenido: el mismo fichero exacto devuelve el documento ya creado; la misma factura en un fichero distinto es duplicado de negocio. | RF-06, RF-07 |
| D6 | Fallo total de extracción: estado de error visible, fuera de la cola, con reintento. La extracción parcial con campos a null es un problema detectado y va a NECESITA_REVISION. | RF-14, RF-15, RF-16, RF-18 |
| D7 | Fichero no válido por tipo o tamaño: se rechaza la petición sin crear documento. | RF-02, RF-03 |
| D8 | Decidir un documento en estado final: error, sin cambiar nada, con el intento registrado en auditoría. | RF-55, RF-62 |
| D9 | Extracción síncrona en este corte: la subida extrae y valida antes de responder; `201` en la primera subida y `200` con el documento existente en la repetición idempotente. RECIBIDO y EXTRAYENDO existen en el modelo y en la auditoría, no como estados observables en curso (PA-04). | RF-01, RF-06, RF-08, RF-09 |
| D10 | La subida acepta PDF e imagen (PA-01). | RF-01, RF-02 |
| D11 | El extractor simulado produce cada escenario mediante un registro de escenarios reconocido por el contenido del fichero, de forma determinista y reproducible, incluido un fallo total y un fallo en el primer intento que responde en el reintento. El registro es andamiaje del piloto (PA-05, PA-06, PA-25). | RF-12, RF-13, RF-16 |
| D12 | Código genérico `MISSING_FIELD`, con el campo afectado, para cualquier campo obligatorio ausente sin código específico. Los códigos del golden dataset no cambian (PA-07). | RF-18 |
| D13 | El motivo es opcional al aprobar desde LISTO_PARA_REVISAR y obligatorio al rechazar y al aprobar desde NECESITA_REVISION (PA-15). | RF-49 a RF-53, RF-61 |
| D14 | En duplicados, el emisor se identifica por el NIF normalizado (sin separadores, en mayúsculas) y el importe es el total. Sin NIF no se evalúa duplicado (PA-11). | RF-37, RF-38, RF-39 |
| D15 | Los duplicados se comparan contra documentos en revisión o aprobados; no contra rechazados ni en error de extracción (PA-10). | RF-37, RF-38, RF-39 |
| D16 | Reenviar el mismo fichero exacto de un documento en estado final devuelve ese documento, en su estado final, con `200`, sin crear otro ni reabrirlo (PA-12). | RF-06 |
| D17 | El actor en la auditoría es solo el rol, «cliente», «revisor» o «sistema», sin identificador libre del cliente (PA-18). La subida y el reintento son del rol «cliente». | RF-59 |
| D18 | El reintento de extracción vuelve a comprobar duplicados (PA-24). | RF-17 |
| D19 | `FUTURE_DATE` se juzga contra la fecha actual del sistema en el momento de la extracción. La fecha de referencia fija es solo del golden dataset (PA-09). | RF-25 |
| D20 | Un fichero rechazado en la subida no se audita, porque no crea documento; queda como error de cliente en el registro de la aplicación (PA-23). | RF-02, RF-03, RF-04 |
| D21 | Campos obligatorios de una factura: nombre y NIF del emisor, número de factura, fecha de emisión, divisa, al menos una línea, subtotal, tipo de IVA, importe de IVA y total. El cliente no es obligatorio. Cada ausencia es `MISSING_FIELD` con el campo afectado, salvo las que tienen código propio (PA-07). | RF-18 |
| D22 | `SUBTOTAL_MISMATCH` cuando la suma de líneas menos el descuento no da el subtotal impreso (PA-07). | RF-31 |
| D23 | Tamaño máximo de fichero: 10 MB (PA-02). | RF-01, RF-03 |
| D24 | Un fichero vacío se rechaza sin crear documento. Un fichero corrupto que supera la detección de tipo crea documento y cae en error de extracción (PA-03). | RF-05 |
| D25 | `NOT_AN_INVOICE` cuando el tipo extraído es ticket o desconocido; una rectificativa no lo dispara (PA-08). | RF-33 |
| D26 | Las subidas simultáneas del mismo fichero exacto producen un solo documento. La misma factura en ficheros distintos crea dos documentos y el segundo en confirmarse se marca duplicado (PA-13). | RF-72, RF-73 |
| D27 | Si se aprueba y se rechaza a la vez, gana la primera decisión confirmada; la segunda recibe error de conflicto y el intento queda en auditoría (PA-14). | RF-58 |
| D28 | Motivo de texto libre, de 1 a 500 caracteres, recortado; vacío cuenta como ausente (PA-16). | RF-54 |
| D29 | Toda transición inválida devuelve error de conflicto sin cambiar el documento. El reintento solo es válido desde error de extracción; aprobar, solo desde LISTO_PARA_REVISAR y NECESITA_REVISION; rechazar, además, desde error de extracción (D40) (PA-17). | RF-16, RF-56 |
| D30 | La auditoría se consulta incluida en el detalle del documento, en orden cronológico, sin operación separada (PA-19). | RF-47, RF-63 |
| D31 | El fichero original es descargable desde la API (PA-20). | RF-67, RF-69 |
| D32 | Los problemas son una lista de objetos con código, campo afectado cuando aplique y documento relacionado cuando sea duplicado (PA-21). | RF-74 |
| D33 | La cola se ordena por llegada, el más antiguo primero, con paginación por límite (máximo 100) y desplazamiento, y filtro por estado (PA-22). El límite por defecto y el listado por estado, en D45. | RF-45 |
| D34 | Un contenido no registrado en el extractor simulado devuelve la extracción limpia genérica (PA-05). | RF-75 |
| D35 | El registro de escenarios incluye los 20 casos del golden dataset en versión PDF o imagen, uno de extracción parcial, el de fallo total y el de fallo con reintento (PA-25). | RF-13 |
| D36 | Máximo de tres intentos de extracción completados con fallo por documento (D42); agotados, el error es definitivo y solo cabe rechazar (PA-06). | RF-70 |
| D37 | Con varias coincidencias de duplicado se enlaza el documento coincidente más antiguo (PA-10). | RF-37, RF-38 |
| D38 | Un documento en EXTRAYENDO tras un reinicio pasa al arrancar a error de extracción reintentable (PA-04). | RF-71 |
| D39 | La fecha actual para `FUTURE_DATE` se obtiene en una zona horaria configurable, `Europe/Madrid` por defecto (PA-09). | RF-25 |
| D40 | Desde error de extracción se puede rechazar el documento con motivo obligatorio, en cualquier momento. Aprobar desde ese estado sigue prohibido (PA-26). | RF-52, RF-56, RF-70 |
| D41 | Primero se valida que el fichero es un PDF o imagen estructuralmente legible; si no lo es, error de extracción. Solo un fichero legible y no registrado devuelve la extracción limpia genérica (PA-27). | RF-05, RF-75 |
| D42 | Un intento de extracción interrumpido por un reinicio no cuenta para el límite de tres, que es de intentos completados con fallo; el documento queda reintentable (PA-28). | RF-16, RF-70, RF-71 |
| D43 | `LINE_AMOUNT_MISMATCH` cuando el importe de una línea no es cantidad por precio unitario redondeado al céntimo (HALF_UP). | RF-77 |
| D44 | Los intentos de transición inválida se auditan. «Sin cambiar nada» se refiere al documento, no al registro. | RF-16, RF-56, RF-62, RF-70 |
| D45 | La cola y el listado por estado se paginan, con límite por defecto de 50 y máximo de 100. | RF-45, RF-76 |
| D46 | Un documento que un reinicio deje en RECIBIDO pasa al arrancar a error de extracción reintentable, igual que en EXTRAYENDO. | RF-71 |
| D47 | Se aceptan: el motivo ausente como error 400; que dos ficheros distintos no registrados se marquen duplicados entre sí por devolver la misma factura genérica; y que los tests del caso `future-date` fijen el reloj. | RF-25, RF-53, RF-75 |
| D48 | Al decidir sobre un documento existente se comprueba primero el estado y después el motivo. Si el estado no admite la decisión, error de conflicto (`409`) y se audita el intento, venga como venga el cuerpo. El `400` por motivo ausente solo aparece cuando la decisión era admisible (PA-29). | RF-51, RF-53, RF-55, RF-56 |
| D49 | El listado por estado se ordena del más antiguo al más reciente, igual que la cola. | RF-76 |
| D50 | Todo intento de decidir sobre un documento existente queda auditado, salga bien o mal, incluida la falta de motivo sobre un documento que admite la decisión. | RF-51, RF-53, RF-54, RF-61, RF-62 |
| D51 | Cuando un intento auditado trae un motivo de más de 500 caracteres, la auditoría lo guarda recortado a 500, anotando que se recortó y la longitud original recibida (PA-30). | RF-54, RF-62 |
| D52 | Una validación aritmética (cuadre de línea, subtotal, IVA y total) solo se ejecuta si todos sus operandos están presentes. Si falta uno, se registra el problema de ausencia que corresponda y no se acumulan códigos de cuadre en cascada. | RF-19, RF-78 |
| D53 | `TAX_MISMATCH` se comprueba contra el subtotal impreso, no contra la suma de líneas menos el descuento. Un documento con `SUBTOTAL_MISMATCH` no acumula `TAX_MISMATCH` si su IVA cuadra con el subtotal impreso. | RF-26, RF-30, RF-31 |
| D54 | El documento llama «golden dataset» al conjunto de facturas de referencia, también en títulos y referencias a sus casos. | — |
| D55 | La especificación pasa a estar aprobada, con fecha 2026-12-21. | — |
| D56 | Los códigos de duplicado no los produce el extractor simulado, sino la comparación contra los documentos existentes: el registro de escenarios aporta la extracción, y el estado previo del sistema, el contexto. | RF-13 |
| D57 | En los listados, un `status` inexistente, un `limit` negativo, cero o no numérico, o un `offset` negativo o no numérico devuelven `400` con código estable, sin lista. Un `limit` mayor de 100 se recorta a 100. | RF-45, RF-76 |
| D58 | El mensaje de toda respuesta de error está en español, y el test lo comprueba. | RF-68 |
| D59 | `alreadyExisted` va siempre presente en la respuesta de la subida: `false` en la primera y `true` en la repetición idempotente. | RF-01, RF-06 |
| D60 | Si a una línea presente le falta cantidad, precio unitario o importe, se registra `MISSING_FIELD` con el campo afectado, indicando la línea (p. ej. `lines[0].quantity`). El descuento a `null` en una factura o rectificativa significa «no se sabe» y también es `MISSING_FIELD`, salvo que el documento lleve `ILLEGIBLE` o `NOT_AN_INVOICE`, que suprimen los problemas de ausencia. Sin descuento se representa como `"0.00"`, nunca como `null` (PA-31). | RF-10, RF-18, RF-78 |
| D61 | `TOTAL_MISMATCH` se comprueba contra el subtotal impreso más el IVA impreso. La suma calculada de líneas menos descuento solo alimenta `SUBTOTAL_MISMATCH` (PA-32). | RF-27, RF-28, RF-30 |
| D62 | Pedir la cola de revisión con un `status` que existe pero no es de la cola devuelve `400` con código estable, igual que un `status` inexistente; no se devuelve una lista vacía (PA-33). | RF-45 |
| D63 | Si coinciden emisor y número de factura pero falta el total (en alguno de los dos documentos o en ambos), se registra `POSSIBLE_DUPLICATE_OF` (PA-34). | RF-37, RF-38 |
| D64 | Si hay a la vez un coincidente de igual importe y otro de importe distinto, se registran `DUPLICATE_OF` y `POSSIBLE_DUPLICATE_OF`, cada uno con su documento relacionado (PA-35). | RF-37, RF-38, RF-41 |
| D65 | El contrato añade los códigos de error `INTERNAL_ERROR`, `ROUTE_NOT_FOUND` y `METHOD_NOT_ALLOWED` (PA-37). | RF-68 |
| D66 | Los 10 MB de tamaño máximo son 10 485 760 bytes (PA-38). | RF-01, RF-03 |
| D67 | Una fecha de emisión impresa imposible (p. ej. 31/02/2026) se marca con un código propio, `INVALID_ISSUE_DATE`, con `issueDate` a `null`. No es `MISSING_ISSUE_DATE`: la fecha está, pero no existe (PA-39). | RF-13, RF-18, RF-22, RF-79 |
| D68 | El cuerpo de la petición al aprobar o rechazar admite como máximo 16 KB (16 384 bytes) (PA-42). Si lo supera y el estado admite la decisión, la respuesta es `400` `INVALID_REQUEST`, también cuando el motivo es demasiado largo (no `REASON_REQUIRED`); si el estado no la admite, sigue siendo `409`. En ambos casos el intento se audita sin motivo ni longitud, anotando que se superó el límite; es una excepción a D51 (PA-43). | RF-54, RF-62 |
| D69 | Las decisiones simultáneas sobre un documento en ERROR_EXTRACCION se tratan como sobre uno en revisión: gana la primera confirmada y la segunda recibe `DECISION_CONFLICT`, con el intento auditado (PA-44). | RF-58 |
| D70 | Una factura sin divisa produce solo `MISSING_FIELD` (campo `currency`), sin `UNSUPPORTED_CURRENCY` (PA-45). | RF-18, RF-34 |
| D71 | Un fallo interno sin reinicio que deje un documento en RECIBIDO o EXTRAYENDO lo pasa a ERROR_EXTRACCION, reintentable y sin contar intento (PA-46). | RF-70, RF-80 |
| D72 | El fichero se valida en este orden: vacío, tamaño y tipo. Se responde solo con el primer incumplimiento (PA-47). | RF-02, RF-03, RF-05 |
| D73 | Si en ERROR_EXTRACCION llegan a la vez un rechazo y una aprobación y se confirma el rechazo, la aprobación recibe `DOCUMENT_NOT_REVIEWABLE`, porque ese estado nunca la admite (PA-48). | RF-56, RF-58 |
| D74 | La segunda de dos decisiones simultáneas recibe `DECISION_CONFLICT` aunque su cuerpo no sea válido o le falte el motivo: primero el estado y después el cuerpo, como en D48 (PA-49). | RF-54, RF-58 |
| D75 | Si tampoco puede registrarse el paso a ERROR_EXTRACCION tras un fallo interno, el documento nunca se muestra en curso: las respuestas que lo devolverían dan `INTERNAL_ERROR` (PA-50). | RF-06, RF-47, RF-80 |
| D76 | El número de intento cuenta los intentos iniciados, también los interrumpidos; el límite de tres sigue siendo de intentos completados con fallo, como en D42 (PA-51). | RF-12, RF-70 |
| D77 | Una excepción inesperada del extractor es un fallo total de la extracción y cuenta como intento (PA-52). | RF-14, RF-80 |
| D78 | El tipo del fichero se determina por la firma inicial de su contenido, no por la extensión ni por el tipo declarado (PA-53). | RF-02, RF-05 |

## 3. Requisitos

### 3.1 Subida de ficheros

- **RF-01** *(Evento)* Cuando un cliente envía un fichero de un tipo permitido y de tamaño no superior a 10 MB (10 485 760 bytes), el sistema deberá crear un documento, registrar su recepción con estado RECIBIDO, extraerlo y validarlo antes de responder y devolver `201` con el documento, su identificador y `alreadyExisted: false`, salvo fallo interno (RF-80). Los tipos permitidos son PDF e imagen (PNG, JPEG). El cliente no puede asumir que el estado recibido en la respuesta de la subida sea el estado final para siempre.
- **RF-02** *(No deseado)* Si el fichero enviado, no vacío y de tamaño no superior a 10 MB, no es de un tipo permitido, entonces el sistema deberá rechazar la petición indicando que el tipo no se admite y no deberá crear ningún documento. El rechazo no se audita: queda como error de cliente en el registro de la aplicación. El tipo se determina por la firma inicial del contenido, no por la extensión ni por el tipo declarado.
- **RF-03** *(No deseado)* Si el tamaño del fichero enviado supera los 10 MB (10 485 760 bytes), sea cual sea su tipo, entonces el sistema deberá rechazar la petición indicando que el fichero es demasiado grande y no deberá crear ningún documento. El rechazo no se audita: queda como error de cliente en el registro de la aplicación.
- **RF-04** *(No deseado)* Si la petición de subida no incluye ningún fichero, entonces el sistema deberá rechazarla indicando que falta el fichero y no deberá crear ningún documento. El rechazo no se audita: queda como error de cliente en el registro de la aplicación.
- **RF-05** *(No deseado)* Si el fichero enviado está vacío, entonces el sistema deberá rechazar la petición sin crear ningún documento y anotar un error de cliente en el registro de la aplicación. El fichero se comprueba en este orden: vacío, tamaño y tipo, y se responde solo con el primer incumplimiento. Si un fichero que supera la detección de tipo no es un PDF o imagen estructuralmente legible, el sistema deberá crear el documento y registrar su paso a ERROR_EXTRACCION.
- **RF-06** *(Evento)* Cuando un cliente envía un fichero cuyo contenido es idéntico, byte a byte, al de un documento ya creado, el sistema deberá devolver `200` con ese documento existente y `alreadyExisted: true`, sin crear otro y sin modificar su estado ni su historial; si está en un estado final, lo devuelve en ese estado y no lo reabre. Excepción: el caso de RF-80 en que el documento sigue en curso.
- **RF-07** *(Evento)* Cuando un cliente envía un fichero cuyo contenido difiere del de todos los documentos existentes aunque corresponda a la misma factura, el sistema deberá crear un documento nuevo, sujeto a la detección de duplicados de negocio.
- **RF-72** *(No deseado)* Si llegan a la vez varias subidas del mismo fichero exacto, entonces el sistema deberá crear un solo documento y devolver ese mismo documento a todas.
### 3.2 Extracción

- **RF-08** *(Evento)* Cuando un documento se ha registrado en RECIBIDO, el sistema deberá iniciar su extracción y registrar el paso a EXTRAYENDO. La extracción es síncrona: se completa antes de responder a la subida.
- **RF-09** *(Ubicuo)* El sistema deberá registrar RECIBIDO y EXTRAYENDO en el modelo y en la auditoría, sin ofrecerlos como estados observables en curso, y no deberá incluir en la cola de revisión un documento en ninguno de los dos.
- **RF-10** *(Evento)* Cuando la extracción de un documento se completa, el sistema deberá registrar los campos extraídos (tipo de documento, emisor, cliente, número de factura, fecha de emisión, divisa, líneas, descuento, base imponible, tipo de IVA, IVA y total), con los campos ausentes a null y sin inventar ningún valor. En una factura o rectificativa sin descuento, el descuento es "0.00", nunca null; null significa que no se sabe.
- **RF-11** *(Ubicuo)* El sistema deberá representar los importes, las cantidades y los precios unitarios como cadenas decimales con punto, y el tipo de IVA como porcentaje ("21", no 0,21).
- **RF-12** *(Ubicuo)* El extractor simulado deberá devolver siempre el mismo resultado ante el mismo contenido de fichero (y el mismo número de intento). El escenario se reconoce por el contenido del fichero en un registro de escenarios. El registro es andamiaje del piloto y desaparece con el extractor real. El número de intento cuenta los intentos iniciados (cada paso registrado a EXTRAYENDO), también los interrumpidos; el límite de tres de RF-70 sigue siendo de intentos completados con fallo.
- **RF-13** *(Ubicuo)* El extractor simulado deberá poder producir, mediante el registro de escenarios y de forma reproducible, un resultado que lleve un documento a cada uno de los estados LISTO_PARA_REVISAR, NECESITA_REVISION y ERROR_EXTRACCION, y cada uno de los códigos de problema salvo los de duplicado. `DUPLICATE_OF` y `POSSIBLE_DUPLICATE_OF` no los produce el extractor, sino la comparación contra los documentos existentes (RF-37, RF-38): el registro aporta la extracción, y el estado previo del sistema, el contexto. El registro deberá incluir los 20 casos del golden dataset en versión PDF o imagen, un escenario de extracción parcial, uno de fecha de emisión imposible, uno de fallo total y otro que falla en el primer intento y responde en el reintento.
- **RF-75** *(Evento)* Cuando el extractor simulado recibe un fichero estructuralmente legible cuyo contenido no está en el registro de escenarios, deberá devolver la extracción limpia genérica. La legibilidad se comprueba antes de consultar el registro.
- **RF-14** *(No deseado)* Si la extracción de un documento falla por completo, entonces el sistema deberá conservar el documento, registrar su paso a ERROR_EXTRACCION con la causa del fallo y no incluirlo en la cola de revisión. Una excepción inesperada del extractor es un fallo total y cuenta como intento completado con fallo.
- **RF-15** *(Estado)* Mientras un documento esté en ERROR_EXTRACCION, el sistema deberá mostrarlo al consultarlo por identificador y al listar documentos por ese estado.
- **RF-16** *(Evento)* Cuando se solicita el reintento de la extracción de un documento en ERROR_EXTRACCION con menos de tres intentos completados con fallo, el sistema deberá registrar el paso a EXTRAYENDO y repetir la extracción. Desde cualquier otro estado deberá responder con un error de conflicto sin cambiar el documento y auditar el intento.
- **RF-17** *(Evento)* Cuando se completa un reintento de extracción, el sistema deberá ejecutar las validaciones sobre el nuevo resultado y volver a comprobar los duplicados.
- **RF-70** *(No deseado)* Si un documento acumula tres intentos de extracción completados con fallo, contando el inicial, entonces su error es definitivo: el sistema deberá responder a un nuevo reintento con un error de conflicto sin cambiar el documento, auditar el intento y admitir solo su rechazo. Un intento interrumpido por un reinicio o por un fallo interno no cuenta.
- **RF-71** *(Evento)* Cuando el sistema arranca y hay documentos en RECIBIDO o EXTRAYENDO, deberá registrar su paso a ERROR_EXTRACCION, reintentable.
- **RF-80** *(No deseado)* Si un fallo interno sin reinicio deja un documento en RECIBIDO o EXTRAYENDO, entonces el sistema deberá registrar su paso a ERROR_EXTRACCION, reintentable y sin contar intento, y responder `INTERNAL_ERROR`. Una excepción inesperada del extractor no es este caso (RF-14). Si tampoco puede registrar ese paso, el documento queda como estaba hasta el siguiente arranque (RF-71), pero nunca se muestra en curso: las respuestas que lo devolverían (la subida idéntica y el detalle) dan `INTERNAL_ERROR`, y la cola y los listados no lo incluyen.
- **RF-18** *(No deseado)* Si a una factura o rectificativa le falta un campo obligatorio (nombre del emisor, NIF del emisor, número de factura, fecha de emisión, divisa, al menos una línea, subtotal, tipo de IVA, importe de IVA o total) sin que haya fallo total, entonces el sistema deberá registrarlo como problema y enviar el documento a NECESITA_REVISION, sin pasar por ERROR_EXTRACCION. Cada ausencia es MISSING_FIELD con el campo afectado, salvo las que tienen código propio (RF-20 a RF-23, RF-32 y RF-33). Una fecha de emisión impresa imposible no es una ausencia (RF-79). El cliente no es obligatorio. También es MISSING_FIELD la falta de cantidad, precio unitario o importe en una línea presente, con el campo indicando la línea (p. ej. `lines[0].quantity`), y el descuento a null (campo `discountAmount`), salvo, para el descuento, que el documento lleve ILLEGIBLE o NOT_AN_INVOICE, que suprimen los problemas de ausencia.
### 3.3 Validaciones

- **RF-19** *(Evento)* Cuando la extracción de un documento se completa, el sistema deberá ejecutar todas las validaciones que tengan sus operandos (RF-78) y registrar todos los problemas detectados, no solo el primero.
- **RF-20** *(No deseado)* Si el emisor extraído no tiene NIF, entonces el sistema deberá registrar el problema MISSING_ISSUER_TAX_ID.
- **RF-21** *(No deseado)* Si el documento extraído no tiene número de factura, entonces el sistema deberá registrar el problema MISSING_INVOICE_NUMBER.
- **RF-22** *(No deseado)* Si el documento extraído no tiene fecha de emisión, entonces el sistema deberá registrar el problema MISSING_ISSUE_DATE. Una fecha impresa imposible no cuenta como ausente (RF-79).
- **RF-23** *(No deseado)* Si el documento contiene una fecha de emisión que admite más de una interpretación, entonces el sistema deberá registrar el problema AMBIGUOUS_DATE, dejar la fecha de emisión a null y no registrar además MISSING_ISSUE_DATE.
- **RF-24** *(Ubicuo)* El sistema no deberá asumir el locale ni el formato de una fecha: solo deberá convertir a una fecha ISO una fecha que el propio documento haga inequívoca.
- **RF-79** *(No deseado)* Si el documento contiene una fecha de emisión impresa que en ninguna de las interpretaciones que el documento admite corresponde a un día existente (p. ej. 31/02/2026), entonces el sistema deberá registrar el problema INVALID_ISSUE_DATE, dejar la fecha de emisión a null y no registrar además MISSING_ISSUE_DATE ni MISSING_FIELD por ella.
- **RF-25** *(No deseado)* Si la fecha de emisión es posterior a la fecha actual del sistema en el momento de la extracción, obtenida en una zona horaria configurable (`Europe/Madrid` por defecto), entonces el sistema deberá registrar el problema FUTURE_DATE. La fecha de referencia fija es solo del golden dataset.
- **RF-26** *(No deseado)* Si el IVA indicado no es igual al subtotal impreso en el documento multiplicado por el tipo y dividida entre 100, redondeado al céntimo con los medios céntimos hacia arriba, entonces el sistema deberá registrar el problema TAX_MISMATCH. No se usa la suma calculada de líneas menos descuento: un documento con SUBTOTAL_MISMATCH cuyo IVA cuadra con el subtotal impreso no acumula TAX_MISMATCH.
- **RF-27** *(No deseado)* Si el total indicado no es igual al subtotal impreso más el IVA impreso, entonces el sistema deberá registrar el problema TOTAL_MISMATCH.
- **RF-28** *(Ubicuo)* El sistema no deberá registrar TOTAL_MISMATCH cuando el total indicado es el subtotal impreso más el IVA impreso, aunque el IVA indicado sea incorrecto.
- **RF-29** *(Ubicuo)* El sistema deberá aplicar las mismas reglas de cuadre a los importes negativos de una factura rectificativa, con el tipo de IVA positivo.
- **RF-30** *(Ubicuo)* El sistema deberá restar el descuento antes de impuestos: la suma de los importes de línea menos el descuento se compara con el subtotal impreso (RF-31), y el IVA se juzga sobre el subtotal impreso (RF-26), no sobre esa suma. La suma calculada solo alimenta SUBTOTAL_MISMATCH: el total también se juzga sobre el subtotal impreso (RF-27).
- **RF-31** *(No deseado)* Si la suma de los importes de línea menos el descuento no da el subtotal impreso, entonces el sistema deberá registrar el problema SUBTOTAL_MISMATCH.
- **RF-77** *(No deseado)* Si el importe de una línea no es cantidad por precio unitario redondeado al céntimo (HALF_UP), entonces el sistema deberá registrar el problema LINE_AMOUNT_MISMATCH con el campo afectado.
- **RF-78** *(Estado)* Mientras falte alguno de los operandos de una validación aritmética (cuadre de línea, subtotal, IVA o total), el sistema no deberá ejecutarla ni registrar su código; deberá registrar el problema de ausencia que corresponda, sin acumular códigos de cuadre en cascada.
- **RF-32** *(No deseado)* Si campos clave del documento no pueden leerse, entonces el sistema deberá registrar el problema ILLEGIBLE, dejar a null los campos ilegibles y no registrar además problemas de campo ausente por ellos.
- **RF-33** *(No deseado)* Si el tipo de documento extraído es ticket o desconocido, entonces el sistema deberá registrar el problema NOT_AN_INVOICE y no registrar además problemas por los datos propios de una factura que el documento no tiene. Una rectificativa no lo dispara.
- **RF-34** *(No deseado)* Si el documento tiene divisa y no es EUR, entonces el sistema deberá registrar el problema UNSUPPORTED_CURRENCY. Sin divisa no se registra: solo el problema de ausencia (RF-18).
- **RF-35** *(Evento)* Cuando la validación de un documento termina sin ningún problema, el sistema deberá registrar el paso a LISTO_PARA_REVISAR.
- **RF-36** *(Evento)* Cuando la validación de un documento detecta al menos un problema, el sistema deberá registrar el paso a NECESITA_REVISION y no a LISTO_PARA_REVISAR.
### 3.4 Detección de duplicados

- **RF-37** *(No deseado)* Si un documento tiene el mismo emisor, el mismo número de factura y el mismo importe que un documento en LISTO_PARA_REVISAR, NECESITA_REVISION o APROBADO, entonces el sistema deberá crearlo igualmente, registrar el problema DUPLICATE_OF con el identificador del documento existente y enviarlo a NECESITA_REVISION. El emisor se identifica por su NIF normalizado (sin separadores, en mayúsculas) y el importe es el total; sin NIF no se evalúa duplicado. Si hay varias coincidencias de igual importe, se enlaza la más antigua. Si además hay coincidencias de las de RF-38, se registran los dos problemas, cada uno con su documento.
- **RF-38** *(No deseado)* Si un documento tiene el mismo emisor y el mismo número de factura que un documento en LISTO_PARA_REVISAR, NECESITA_REVISION o APROBADO pero un importe distinto, o falta el total en alguno de los dos o en ambos, entonces el sistema deberá crearlo, registrar el problema POSSIBLE_DUPLICATE_OF con el identificador del documento en conflicto y enviarlo a NECESITA_REVISION. El emisor se identifica por su NIF normalizado (sin separadores, en mayúsculas) y el importe es el total; sin NIF no se evalúa duplicado. Si hay varias coincidencias de importe distinto o sin total, se enlaza la más antigua. Si además hay coincidencias de las de RF-37, se registran los dos problemas, cada uno con su documento.
- **RF-39** *(Ubicuo)* El sistema no deberá marcar como duplicado un documento cuyo NIF de emisor normalizado o cuyo número de factura difieren de los de todos los documentos en LISTO_PARA_REVISAR, NECESITA_REVISION o APROBADO, ni evaluar duplicado si el documento no tiene NIF de emisor. Los documentos RECHAZADO o en ERROR_EXTRACCION no cuentan.
- **RF-40** *(Ubicuo)* El sistema no deberá marcar un documento como duplicado de sí mismo.
- **RF-73** *(No deseado)* Si llegan a la vez la misma factura en ficheros distintos, entonces el sistema deberá crear un documento por fichero y marcar como duplicado el segundo en confirmarse.
- **RF-41** *(Ubicuo)* El detalle de un documento marcado como duplicado o posible duplicado deberá permitir llegar a cada documento enlazado mediante su identificador.
- **RF-42** *(Ubicuo)* Un documento marcado como duplicado deberá poder aprobarse o rechazarse con las mismas reglas que cualquier otro documento en revisión.
- **RF-74** *(Ubicuo)* El sistema deberá representar los problemas como una lista de objetos con el código, el campo afectado cuando aplique y el documento relacionado cuando sea un duplicado.
### 3.5 Cola de revisión y detalle

- **RF-43** *(Ubicuo)* La cola de revisión deberá contener exactamente los documentos en LISTO_PARA_REVISAR y NECESITA_REVISION.
- **RF-44** *(Ubicuo)* Cada entrada de la cola deberá mostrar el identificador, el estado, el nombre del fichero original, el emisor, el número de factura, el total, los problemas detectados y el instante de recepción.
- **RF-45** *(Ubicuo)* La cola deberá ordenarse por llegada, el más antiguo primero, paginarse por límite y desplazamiento, con un límite por defecto de 50 y un máximo de 100 documentos por petición, y permitir filtrar por estado. Un `status` inexistente o existente pero ajeno a la cola (p. ej. APROBADO), un `limit` negativo, cero o no numérico, o un `offset` negativo o no numérico deberán producir un error `400` con código estable, sin devolver lista; un `limit` mayor de 100 se recorta a 100.
- **RF-76** *(Ubicuo)* El listado de documentos por estado deberá ordenarse por llegada, el más antiguo primero, paginarse por límite y desplazamiento, con un límite por defecto de 50 y un máximo de 100 documentos por petición. Un `status` inexistente, un `limit` negativo, cero o no numérico, o un `offset` negativo o no numérico deberán producir un error `400` con código estable, sin devolver lista; un `limit` mayor de 100 se recorta a 100.
- **RF-46** *(Evento)* Cuando un documento sale de LISTO_PARA_REVISAR o NECESITA_REVISION por una decisión, el sistema deberá dejar de mostrarlo en la cola.
- **RF-47** *(Evento)* Cuando se consulta el detalle de un documento, el sistema deberá mostrar su estado, los campos extraídos, los problemas detectados con sus enlaces y su auditoría en orden cronológico. Excepción: el caso de RF-80 en que el documento sigue en curso.
- **RF-48** *(No deseado)* Si se consulta un documento, se pide su fichero original o se solicita su reintento con un identificador que no existe, entonces el sistema deberá responder con un error de documento no encontrado.
- **RF-69** *(Evento)* Cuando se solicita el fichero original de un documento existente, el sistema deberá devolverlo con el mismo contenido que se subió.
### 3.6 Decisión del revisor

- **RF-49** *(Evento)* Cuando un revisor aprueba un documento en LISTO_PARA_REVISAR, indicando o no un motivo, el sistema deberá registrar el paso a APROBADO.
- **RF-50** *(Evento)* Cuando un revisor aprueba un documento en NECESITA_REVISION indicando un motivo, el sistema deberá registrar el paso a APROBADO con el motivo y los problemas que tenía el documento.
- **RF-51** *(No deseado)* Si un revisor intenta aprobar un documento en NECESITA_REVISION sin indicar un motivo, entonces el sistema deberá rechazar la petición con un error de motivo obligatorio, no deberá modificar el documento y deberá auditar el intento. Excepción (D68): si el cuerpo supera 16 384 bytes, la respuesta es `400` `INVALID_REQUEST` y no el error de motivo obligatorio, y el intento se audita sin motivo ni longitud (RF-54, RF-62).
- **RF-52** *(Evento)* Cuando un revisor rechaza un documento en LISTO_PARA_REVISAR, NECESITA_REVISION o ERROR_EXTRACCION indicando un motivo, el sistema deberá registrar el paso a RECHAZADO con el motivo.
- **RF-53** *(No deseado)* Si un revisor intenta rechazar un documento en LISTO_PARA_REVISAR, NECESITA_REVISION o ERROR_EXTRACCION sin indicar un motivo, entonces el sistema deberá rechazar la petición con un error de motivo obligatorio, no deberá modificar el documento y deberá auditar el intento. Excepción (D68): si el cuerpo supera 16 384 bytes, la respuesta es `400` `INVALID_REQUEST` y no el error de motivo obligatorio, y el intento se audita sin motivo ni longitud (RF-54, RF-62).
- **RF-54** *(Ubicuo)* El motivo es texto libre. El sistema deberá recortar sus espacios iniciales y finales, tratar como ausente el motivo que quede vacío y rechazar el que supere los 500 caracteres. Estas comprobaciones se hacen solo si el estado admite la decisión, y su rechazo se audita. El cuerpo de la petición de aprobar o rechazar admite como máximo 16 384 bytes (16 KB): si lo supera y el estado admite la decisión, el sistema deberá rechazarla con `400` `INVALID_REQUEST`, sin modificar el documento, y no con un error de motivo obligatorio, ni siquiera cuando el motivo sea demasiado largo o falte. Lo que la auditoría guarda de un motivo demasiado largo o de un cuerpo que supera el límite lo fija RF-62.
- **RF-55** *(No deseado)* Si un revisor intenta aprobar o rechazar un documento en APROBADO o RECHAZADO, entonces el sistema deberá responder con un error de documento ya decidido, no deberá modificar el documento ni su decisión anterior y deberá registrar el intento en la auditoría. El estado se comprueba antes que el cuerpo de la petición: la respuesta es la misma venga como venga este.
- **RF-56** *(No deseado)* Si se intenta aprobar un documento en ERROR_EXTRACCION, o aprobar o rechazar uno en RECIBIDO o EXTRAYENDO, entonces el sistema deberá responder con un error de conflicto (documento no revisable), no deberá modificar el documento y deberá auditar el intento. El estado se comprueba antes que el cuerpo de la petición: la respuesta es la misma venga como venga este. Lo mismo vale si la aprobación de un documento en ERROR_EXTRACCION llega a la vez que un rechazo que se confirma antes.
- **RF-57** *(No deseado)* Si se intenta decidir sobre un documento cuyo identificador no existe, entonces el sistema deberá responder con un error de documento no encontrado.
- **RF-58** *(No deseado)* Si dos decisiones sobre el mismo documento llegan a la vez, entonces el sistema deberá aplicar la primera confirmada, responder a la segunda con un error de conflicto y registrar ese intento en la auditoría. Si la segunda pedía una decisión que el estado admitía, el error es `DECISION_CONFLICT` sea cual sea su cuerpo, también sin el motivo obligatorio, con un motivo demasiado largo, no interpretable o de más de 16 384 bytes: prevalece sobre RF-51, RF-53 y RF-54. Si el estado no la admitía (aprobar en ERROR_EXTRACCION), se aplica RF-56.
### 3.7 Auditoría

- **RF-59** *(Evento)* Cuando un documento cambia de estado, el sistema deberá registrar el documento, el estado de origen, el estado de destino, el instante, el evento que lo causó y el actor que lo provocó. El actor es solo el rol, «cliente», «revisor» o «sistema» (la subida y el reintento son del cliente), sin identificador libre del cliente.
- **RF-60** *(Evento)* Cuando un documento pasa a LISTO_PARA_REVISAR o a NECESITA_REVISION, el sistema deberá registrar en la auditoría el resultado de las validaciones, con la lista de códigos de problema (vacía si no hay).
- **RF-61** *(Evento)* Cuando un revisor aprueba o rechaza un documento, el sistema deberá registrar en la auditoría el motivo indicado, cuando lo haya.
- **RF-62** *(Evento)* Cuando se rechaza un intento de decidir sobre un documento existente (estado que no admite la decisión, motivo ausente o demasiado largo, cuerpo no interpretable o de más de 16 384 bytes, o segunda de dos decisiones simultáneas) o un reintento de extracción (estado que no lo admite o sin intentos disponibles), el sistema deberá registrar el intento en la auditoría con la acción intentada, el motivo recibido si lo hay, el actor, el instante y el estado actual, sin tratarlo como una transición. Si el motivo recibido supera los 500 caracteres, sea cual sea la causa del rechazo, deberá guardarlo recortado a 500, anotando que se recortó y la longitud original recibida. Como excepción, si el cuerpo de una petición de aprobar o rechazar supera los 16 384 bytes, sea cual sea la respuesta, deberá registrar el intento sin motivo ni longitud, anotando que se superó el límite.
- **RF-63** *(Ubicuo)* Los registros de auditoría deberán mostrarse en orden cronológico y no deberán poder modificarse ni eliminarse mediante la API. Se consultan incluidos en el detalle del documento, sin operación separada.
- **RF-64** *(Ubicuo)* El sistema no deberá cambiar el estado de un documento sin registrar su transición, ni registrar una transición sin cambiar el estado.
### 3.8 Persistencia y errores

- **RF-65** *(Ubicuo)* Los documentos, sus campos extraídos, sus problemas, sus estados, sus decisiones y su auditoría deberán conservarse entre la subida y la revisión, incluso tras reiniciar el sistema.
- **RF-66** *(Evento)* Cuando tras un reinicio del sistema se envía un fichero idéntico a uno ya recibido, el sistema deberá devolver el documento existente sin crear otro.
- **RF-67** *(Ubicuo)* El sistema deberá conservar el fichero original y permitir el reintento de extracción de un documento en ERROR_EXTRACCION, con intentos disponibles, incluso tras un reinicio y sin volver a subir el fichero.
- **RF-68** *(Ubicuo)* Toda respuesta de error deberá incluir un código de error estable y un mensaje en español, también ante un fallo interno (INTERNAL_ERROR), una ruta inexistente (ROUTE_NOT_FOUND) o un método no admitido (METHOD_NOT_ALLOWED).

## 4. Estados y transiciones

```mermaid
stateDiagram-v2
    [*] --> RECIBIDO
    RECIBIDO --> EXTRAYENDO
    EXTRAYENDO --> LISTO_PARA_REVISAR: sin problemas
    EXTRAYENDO --> NECESITA_REVISION: con problemas
    EXTRAYENDO --> ERROR_EXTRACCION: fallo total, fallo interno o reinicio
    RECIBIDO --> ERROR_EXTRACCION: fallo interno o reinicio
    ERROR_EXTRACCION --> EXTRAYENDO: reintento (máximo 3 fallos)
    ERROR_EXTRACCION --> RECHAZADO: motivo obligatorio
    LISTO_PARA_REVISAR --> APROBADO
    LISTO_PARA_REVISAR --> RECHAZADO
    NECESITA_REVISION --> APROBADO: motivo obligatorio
    NECESITA_REVISION --> RECHAZADO: motivo obligatorio
    APROBADO --> [*]
    RECHAZADO --> [*]
```

Estados finales: `APROBADO` y `RECHAZADO`. `ERROR_EXTRACCION` no es final mientras admita reintento. Desde él se puede rechazar en cualquier momento (D40). Como no hay usuarios ni roles, «quién» es el rol funcional que provoca el evento (cliente, revisor, sistema), sin identidad; como actor la auditoría registra solo «cliente», «revisor» o «sistema» (D17).

### 4.1 Transiciones

| Id | Origen | Evento | Destino | Quién | Se registra en auditoría | Requisitos |
|---|---|---|---|---|---|---|
| T-01 | — (no existe) | Recepción de un fichero válido cuyo contenido no existe | RECIBIDO | Cliente | Documento, nombre, tipo y tamaño del fichero, instante | RF-01 |
| T-02 | RECIBIDO | Inicio de la extracción (dentro de la petición de subida) | EXTRAYENDO | Sistema | Número de intento (1) | RF-08 |
| T-03 | EXTRAYENDO | Extracción completa sin problemas | LISTO_PARA_REVISAR | Sistema | Resultado de validación: lista de problemas vacía | RF-35, RF-60 |
| T-04 | EXTRAYENDO | Extracción completa con al menos un problema | NECESITA_REVISION | Sistema | Resultado de validación: códigos de problema y enlaces a documentos relacionados | RF-36, RF-60 |
| T-05 | EXTRAYENDO | Fallo total de la extracción | ERROR_EXTRACCION | Sistema | Causa del fallo y número de intento | RF-14 |
| T-06 | ERROR_EXTRACCION | Solicitud de reintento | EXTRAYENDO | Cliente | Número de intento | RF-16, RF-70 |
| T-07 | LISTO_PARA_REVISAR | Aprobación | APROBADO | Revisor | Motivo (opcional) | RF-49, RF-61 |
| T-08 | LISTO_PARA_REVISAR | Rechazo con motivo | RECHAZADO | Revisor | Motivo (obligatorio) | RF-52, RF-61 |
| T-09 | NECESITA_REVISION | Aprobación con motivo | APROBADO | Revisor | Motivo (obligatorio) y problemas que tenía el documento | RF-50, RF-61 |
| T-10 | NECESITA_REVISION | Rechazo con motivo | RECHAZADO | Revisor | Motivo (obligatorio) y problemas que tenía el documento | RF-52, RF-61 |
| T-11 | EXTRAYENDO | Arranque del sistema tras un reinicio | ERROR_EXTRACCION | Sistema | Causa (extracción interrumpida) y número de intento | RF-71 |
| T-12 | ERROR_EXTRACCION | Rechazo con motivo | RECHAZADO | Revisor | Motivo (obligatorio) | RF-52, RF-61 |
| T-13 | RECIBIDO | Arranque del sistema tras un reinicio | ERROR_EXTRACCION | Sistema | Causa (extracción interrumpida) | RF-71 |
| T-14 | EXTRAYENDO | Fallo interno sin reinicio | ERROR_EXTRACCION | Sistema | Causa (fallo interno) y número de intento | RF-80 |
| T-15 | RECIBIDO | Fallo interno sin reinicio | ERROR_EXTRACCION | Sistema | Causa (fallo interno) | RF-80 |

En todas las transiciones se registran además el documento, el estado de origen y de destino, el instante, el evento y el actor (RF-59).

### 4.2 Eventos que no producen transición

| Id | Estado | Evento | Resultado | Auditoría | Requisitos |
|---|---|---|---|---|---|
| E-01 | APROBADO, RECHAZADO | Aprobar o rechazar, con cualquier cuerpo | Error de documento ya decidido; nada cambia | Se registra el intento (acción intentada, motivo, actor, instante, estado actual); con un cuerpo de más de 16 384 bytes, sin motivo ni longitud y anotando que se superó el límite | RF-55, RF-62 |
| E-02 | LISTO_PARA_REVISAR, NECESITA_REVISION; ERROR_EXTRACCION (rechazar) | Decisión admisible con el motivo ausente donde es obligatorio o de más de 500 caracteres, o con un cuerpo no interpretable o de más de 16 384 bytes | Error `400`; nada cambia. No se aplica a la segunda de dos decisiones simultáneas (E-07) | Se registra el intento; con un cuerpo de más de 16 384 bytes, sin motivo ni longitud y anotando que se superó el límite | RF-51, RF-53, RF-54, RF-62 |
| E-03 | RECIBIDO, EXTRAYENDO (aprobar o rechazar); ERROR_EXTRACCION (aprobar) | Decisión no permitida, con cualquier cuerpo | Error de conflicto (documento no revisable); el documento no cambia | Se registra el intento; con un cuerpo de más de 16 384 bytes, sin motivo ni longitud y anotando que se superó el límite | RF-56, RF-62 |
| E-04 | Cualquiera salvo ERROR_EXTRACCION | Solicitar reintento de extracción | Error de conflicto; el documento no cambia | Se registra el intento | RF-16, RF-62 |
| E-05 | Cualquiera | Subir un fichero de contenido idéntico a uno existente | Se devuelve el documento existente con `200`, también si está en estado final; no se reabre. Excepción: si sigue en curso tras un fallo (RF-80), `INTERNAL_ERROR` | Sin registro: no hay transición | RF-06, RF-80 |
| E-06 | — (no existe) | Subir un fichero no válido | Error; no se crea documento | Sin auditoría; error de cliente en el registro de la aplicación | RF-02, RF-03, RF-04, RF-05 |
| E-07 | LISTO_PARA_REVISAR, NECESITA_REVISION; ERROR_EXTRACCION (rechazar) | Segunda de dos decisiones simultáneas | `DECISION_CONFLICT`, sea cual sea el cuerpo; vale la primera confirmada | Se registra el intento; con un cuerpo de más de 16 384 bytes, sin motivo ni longitud y anotando que se superó el límite | RF-58, RF-62 |
| E-08 | ERROR_EXTRACCION | Reintento con tres fallos completados | Error de conflicto; el documento no cambia | Se registra el intento | RF-70, RF-62 |

## 5. Contrato de API propuesto

Propuesta de contrato; Los importes, cantidades y tipos son cadenas decimales con punto y `taxRate` es un porcentaje (`"21"`), igual que en el golden dataset. Los instantes van en ISO 8601 UTC. Los identificadores de documento son opacos.

### 5.1 Operaciones

| Id | Operación | Entrada | Salida correcta | Requisitos |
|---|---|---|---|---|
| O-1 | `POST /documents` — subir un documento | Petición `multipart/form-data` con la parte `file` (PDF o imagen, máximo 10 MB, es decir, 10 485 760 bytes). | Primera subida: `201 Created` con el documento ya extraído y validado, o en ERROR_EXTRACCION, y `alreadyExisted: false`. Repetición idempotente del mismo contenido: `200 OK` con el documento existente en su estado actual y `alreadyExisted: true`. `alreadyExisted` va siempre presente en la respuesta de la subida. El cliente no puede asumir que el estado de la respuesta sea el final para siempre. | RF-01 a RF-07, RF-72 |
| O-2 | `GET /documents/{id}` — detalle | Identificador del documento. | `200` con el documento completo (sección 5.2), incluida su auditoría en orden cronológico. | RF-47, RF-48, RF-09 |
| O-3 | `GET /documents?status=` — listar documentos por estado | `status` opcional; `limit` (por defecto 50, máximo 100) y `offset`. | `200` con la lista de documentos en resumen, el más antiguo primero; con `status=ERROR_EXTRACCION` muestra los fallidos. Un `limit` mayor de 100 se recorta a 100; parámetros inválidos: `400` `INVALID_REQUEST`, sin lista. | RF-15, RF-09, RF-76 |
| O-4 | `GET /review-queue` — cola de revisión | `limit` (por defecto 50, máximo 100), `offset` y `status` (LISTO_PARA_REVISAR o NECESITA_REVISION). | `200` con los documentos en LISTO_PARA_REVISAR y NECESITA_REVISION, en resumen, el más antiguo primero. Un `limit` mayor de 100 se recorta a 100; parámetros inválidos: `400` `INVALID_REQUEST`, sin lista. Un `status` ajeno a la cola también es inválido. | RF-43 a RF-46 |
| O-5 | `POST /documents/{id}/approval` — aprobar | `{"reason": "…"}`; obligatorio si el documento está en NECESITA_REVISION; opcional en LISTO_PARA_REVISAR; texto de 1 a 500 caracteres tras recortar. Cuerpo de como máximo 16 384 bytes. | `200` con el documento en APROBADO. | RF-49 a RF-51 |
| O-6 | `POST /documents/{id}/rejection` — rechazar | `{"reason": "…"}` obligatorio, de 1 a 500 caracteres tras recortar. Cuerpo de como máximo 16 384 bytes. | `200` con el documento en RECHAZADO. | RF-52 a RF-54; admite documentos en ERROR_EXTRACCION |
| O-7 | `POST /documents/{id}/extraction-retries` — reintentar la extracción | Identificador del documento (sin cuerpo). | `200` con el documento tras el reintento (extracción síncrona). | RF-16, RF-17 |
| O-8 | `GET /documents/{id}/file` — descargar el fichero original | Identificador del documento. | `200` con el contenido original y su tipo. | RF-69 |

### 5.2 Representación de un documento

```json
{
  "id": "<identificador opaco>",
  "status": "NECESITA_REVISION",
  "file": { "name": "total-mismatch.pdf", "contentType": "application/pdf", "sizeBytes": 1234 },
  "receivedAt": "2026-12-20T13:00:00Z",
  "extraction": { "...": "mismo esquema que expected.json del golden dataset, sin expectedIssues" },
  "issues": [ { "code": "TOTAL_MISMATCH" }, { "code": "MISSING_FIELD", "field": "issuer.name" }, { "code": "POSSIBLE_DUPLICATE_OF", "relatedDocumentId": "<id>" } ],
  "decision": { "outcome": "APROBADO", "reason": "…", "decidedAt": "…" },
  "history": [ { "type": "TRANSITION", "from": "EXTRAYENDO", "to": "NECESITA_REVISION", "at": "…", "event": "…", "actor": "SISTEMA", "issues": [ { "code": "TOTAL_MISMATCH" } ] } ]
}
```

- `extraction` es `null` mientras no hay extracción completada o si fue un fallo total.
- `decision` es `null` mientras el documento no está decidido.
- `issues` es una lista de objetos: `code`, `field` cuando aplique y `relatedDocumentId` en los duplicados. Para comparar con el golden dataset, un duplicado se convierte a su forma compuesta (`DUPLICATE_OF:<id>`).
- `history` incluye transiciones y, con `type: "ATTEMPT"`, los intentos rechazados (RF-62), cuyo motivo, si superaba los 500 caracteres, va recortado a 500, con la anotación de recorte y la longitud original recibida (salvo que el cuerpo de la petición superase los 16 384 bytes: entonces la entrada no lleva motivo ni longitud y anota que se superó el límite); forma parte del detalle, en orden cronológico; `actor` es solo el rol: cliente, revisor o sistema.
- `file.contentType` es el tipo detectado por la firma del contenido (PDF, PNG o JPEG), no el declarado; la descarga (O-8) usa el mismo.

### 5.3 Errores

Toda respuesta de error tiene la forma `{"code": "…", "message": "…en español…"}` (RF-68). En las decisiones (O-5 y O-6) se comprueba primero que el documento existe, después su estado y por último el cuerpo (D48).

| Código | Estado HTTP | Cuándo | Requisitos |
|---|---|---|---|
| `FILE_MISSING` | 400 | La subida no incluye fichero. | RF-04 |
| `FILE_TYPE_NOT_ALLOWED` | 415 | Tipo de fichero no permitido. | RF-02 |
| `FILE_TOO_LARGE` | 413 | Tamaño superior a 10 MB (10 485 760 bytes). | RF-03 |
| `FILE_INVALID` | 400 | Fichero vacío. | RF-05 |
| `DOCUMENT_NOT_FOUND` | 404 | El identificador no existe. | RF-48, RF-57 |
| `REASON_REQUIRED` | 400 | Falta el motivo donde es obligatorio, o supera los 500 caracteres, en un documento cuyo estado admite la decisión, con un cuerpo de como máximo 16 384 bytes. No se aplica a la segunda de dos decisiones simultáneas (RF-58). | RF-51, RF-53, RF-54 |
| `DOCUMENT_ALREADY_DECIDED` | 409 | Decisión sobre un documento APROBADO o RECHAZADO. | RF-55 |
| `DOCUMENT_NOT_REVIEWABLE` | 409 | Aprobar o rechazar en RECIBIDO o EXTRAYENDO, o aprobar en ERROR_EXTRACCION. | RF-56 |
| `EXTRACTION_NOT_FAILED` | 409 | Reintento sobre un documento que no está en ERROR_EXTRACCION. | RF-16 |
| `EXTRACTION_ATTEMPTS_EXHAUSTED` | 409 | Reintento con tres intentos completados con fallo. | RF-70 |
| `DECISION_CONFLICT` | 409 | Segunda de dos decisiones simultáneas sobre el mismo documento, si el estado admitía la suya. | RF-58 |
| `INVALID_REQUEST` | 400 | Petición mal formada (cuerpo no interpretable o campos de tipo incorrecto) o, al aprobar o rechazar, cuerpo de más de 16 384 bytes, aunque el motivo sea demasiado largo. En una decisión, solo si el estado la admite y no es la segunda de dos simultáneas (RF-58); si no, `409`. En los listados, `status` inexistente (o, en la cola, ajeno a ella), `limit` negativo, cero o no numérico, u `offset` negativo o no numérico. | RF-68, RF-45, RF-54, RF-76 |
| `INTERNAL_ERROR` | 500 | Fallo interno del sistema. Si deja un documento en curso, además pasa a ERROR_EXTRACCION; si eso no puede registrarse, pedir ese documento también da este error (RF-80). | RF-68, RF-80 |
| `ROUTE_NOT_FOUND` | 404 | La ruta pedida no existe. | RF-68 |
| `METHOD_NOT_ALLOWED` | 405 | La ruta existe pero no admite el método. | RF-68 |

### 5.4 Códigos de problema

Lista cerrada: los códigos exactos del golden dataset, sin cambios, más `MISSING_FIELD` (D12), `SUBTOTAL_MISMATCH` (D22), `LINE_AMOUNT_MISMATCH` (D43) e `INVALID_ISSUE_DATE` (D67). En la API, el documento relacionado de un duplicado va en campo aparte (RF-74).

| Código | Significado | Requisitos | Caso del golden dataset |
|---|---|---|---|
| `TOTAL_MISMATCH` | El total indicado no es subtotal impreso + IVA impreso. | RF-27, RF-28, RF-78 | `total-mismatch` |
| `TAX_MISMATCH` | El IVA indicado no es el porcentaje del subtotal impreso (HALF_UP al céntimo). | RF-26, RF-28 | `tax-mismatch` |
| `MISSING_ISSUER_TAX_ID` | El emisor no tiene NIF. | RF-20 | `missing-tax-id` |
| `MISSING_INVOICE_NUMBER` | No hay número de factura. | RF-21 | `missing-invoice-number` |
| `MISSING_ISSUE_DATE` | No hay fecha de emisión. | RF-22 | `missing-date` |
| `AMBIGUOUS_DATE` | La fecha admite varias interpretaciones; `issueDate` queda a null. | RF-23, RF-24 | `ambiguous-date` |
| `FUTURE_DATE` | La fecha de emisión es posterior a la fecha actual del sistema en el momento de la extracción. | RF-25 | `future-date` |
| `DUPLICATE_OF:<id>` | Mismo NIF de emisor, número y total que el documento `<id>`. | RF-37 | `duplicate-exact` |
| `POSSIBLE_DUPLICATE_OF:<id>` | Mismo NIF de emisor y número que `<id>`, con total distinto o sin total en alguno de los dos. | RF-38 | `duplicate-conflict` |
| `ILLEGIBLE` | Campos clave ilegibles; van a null. | RF-32 | `illegible` |
| `NOT_AN_INVOICE` | El tipo extraído es ticket o desconocido. | RF-33 | `receipt` |
| `UNSUPPORTED_CURRENCY` | Divisa presente y distinta de EUR. | RF-34 | `foreign-currency` |
| `MISSING_FIELD` | Falta un campo obligatorio sin código específico; indica el campo afectado, también el de una línea (`lines[0].quantity`) y `discountAmount`. | RF-18, RF-78 | — |
| `SUBTOTAL_MISMATCH` | La suma de líneas menos el descuento no da el subtotal impreso. | RF-31 | — |
| `LINE_AMOUNT_MISMATCH` | El importe de una línea no es cantidad por precio unitario redondeado al céntimo; indica el campo afectado. | RF-77 | — |
| `INVALID_ISSUE_DATE` | La fecha de emisión impresa no existe; `issueDate` queda a null. | RF-79 | — |

## 6. Casos del golden dataset como entradas de prueba

Los 20 casos de `src/test/resources/golden/` son la fuente de verdad de la extracción y los problemas esperados. `duplicate-exact` y `duplicate-conflict` solo se juzgan con `clean-21` ya recibido; `future-date` se juzga contra una fecha fija (`2026-12-20`), que es solo del golden dataset. Los casos llegan al extractor simulado mediante el registro de escenarios, reconocidos por el contenido de un fichero PDF o imagen. El golden dataset no incluye fallo total de extracción, extracción parcial ni reintento: esos escenarios no tienen caso del golden dataset; la extracción parcial, el fallo total y el fallo seguido de reintento con éxito se incluyen en el registro de escenarios. Tampoco hay caso del golden dataset para `MISSING_FIELD`, `SUBTOTAL_MISMATCH`, `LINE_AMOUNT_MISMATCH` ni `INVALID_ISSUE_DATE`; el registro de escenarios incluye uno de fecha de emisión imposible. Los tests del caso `future-date` fijan el reloj.

## 7. Trazabilidad

Cada requisito se verificará con el test descrito. Niveles: **U** = test unitario de la lógica; **API** = test del contrato de la API; **INT** = test de integración con persistencia real. Los nombres definitivos se fijarán al implementar. Los tests *pendientes* no pueden escribirse hasta responder la pregunta indicada.

| Requisito | Nivel | Test que lo verificará | Estado |
|---|---|---|---|
| RF-01 | API | Subir un PDF o una imagen válidos devuelve `201` con el identificador el documento ya extraído y `alreadyExisted: false`; el historial contiene la recepción en RECIBIDO. | definido |
| RF-02 | API | Subir un fichero de tipo no permitido devuelve el error de tipo no admitido (uno además de más de 10 MB, el de tamaño), la cola y el listado siguen vacíos, no hay auditoría y el registro de la aplicación anota un error de cliente. Un texto llamado `x.pdf` y declarado `application/pdf` se rechaza; un PDF válido con otra extensión y otro tipo declarado se acepta. | definido |
| RF-03 | API | Subir un fichero de 10 485 761 bytes devuelve error de tamaño y no crea documento; uno de exactamente 10 485 760 bytes se acepta. Uno de tipo no permitido y demasiado grande da el error de tamaño. | definido |
| RF-04 | API | Subir sin fichero devuelve el error de fichero ausente y no crea documento. | definido |
| RF-05 | API | Un fichero vacío se rechaza sin crear documento; uno que supera la detección de tipo pero no es legible crea un documento en ERROR_EXTRACCION. El vacío da `FILE_INVALID`, no el error de tipo. | definido |
| RF-06 | API | Subir dos veces el mismo fichero devuelve `201` con `alreadyExisted: false` y después `200` con el mismo identificador y `alreadyExisted: true`, hay un único documento y el historial no cambia; también si el documento está en estado final. | definido |
| RF-07 | API | Subir clean-21 y después otro fichero de contenido distinto con la misma factura crea dos documentos y el segundo queda marcado como duplicado. | definido |
| RF-08 | INT | Tras subir un fichero, el historial contiene la secuencia RECIBIDO → EXTRAYENDO antes de cualquier estado posterior. | definido |
| RF-09 | API | Tras subir un fichero, RECIBIDO y EXTRAYENDO constan en el historial, la respuesta no los da como estado actual y la cola no contiene documentos en ellos. | definido |
| RF-10 | API | El detalle de un documento extraído coincide campo a campo con el expected.json del caso del golden dataset, con null donde el documento no lo dice. Una factura sin descuento devuelve "0.00". | definido |
| RF-11 | API | El detalle de clean-21 devuelve "193.36", "4" y "21" como cadenas, y ningún importe como número. | definido |
| RF-12 | U, INT | Extraer diez veces el mismo contenido produce resultados idénticos. En integración, tras un primer intento interrumpido, el reintento es el intento 2 y los fallos completados siguen en cero. | definido |
| RF-13 | U | Para los escenarios del registro (20 casos del golden dataset, extracción parcial, fecha de emisión imposible, fallo total y fallo con reintento), el extractor devuelve el resultado previsto. Ningún resultado del extractor trae códigos de duplicado; en los casos de duplicado se comprueba solo la extracción. | definido |
| RF-14 | INT | Una entrada que provoca fallo total deja el documento en ERROR_EXTRACCION, con la causa en el historial y ausente de la cola. Un extractor que lanza una excepción inesperada deja el documento en ERROR_EXTRACCION y cuenta el intento. | definido |
| RF-15 | API | Un documento en ERROR_EXTRACCION se recupera por identificador y aparece en el listado filtrado por ese estado. | definido |
| RF-16 | INT | Con el escenario que falla una vez, reintentar registra la transición a EXTRAYENDO y el resultado con éxito; reintentar desde otro estado da conflicto y queda auditado. | definido |
| RF-17 | INT | Un reintento que acierta lleva el documento a LISTO_PARA_REVISAR o NECESITA_REVISION y vuelve a comprobar duplicados. | definido |
| RF-18 | INT | Una factura sin un campo obligatorio va a NECESITA_REVISION con MISSING_FIELD y el campo (o su código propio); sin cliente no genera problema. Una línea sin cantidad, precio o importe da MISSING_FIELD con `lines[n].<campo>`; un descuento a null en factura o rectificativa da MISSING_FIELD `discountAmount`, y no lo da si hay ILLEGIBLE o NOT_AN_INVOICE. | definido |
| RF-19 | U | Un documento con IVA mal y sin número de factura devuelve ambos problemas. | definido |
| RF-20 | U | El caso missing-tax-id produce exactamente MISSING_ISSUER_TAX_ID. | definido |
| RF-21 | U | El caso missing-invoice-number produce exactamente MISSING_INVOICE_NUMBER. | definido |
| RF-22 | U | El caso missing-date produce exactamente MISSING_ISSUE_DATE. | definido |
| RF-23 | U | El caso ambiguous-date produce exactamente AMBIGUOUS_DATE con issueDate null. | definido |
| RF-24 | U | 03/04/2026 sin contexto es ambigua; 16/03/2026 y «16 de marzo de 2026» se convierten a 2026-03-16. | definido |
| RF-25 | U | El caso future-date, con el reloj fijado en la fecha de referencia 2026-12-20, produce FUTURE_DATE. Fuera del golden dataset, el día actual se calcula en la zona configurada (`Europe/Madrid` por defecto). | definido |
| RF-26 | U | El caso tax-mismatch produce exactamente TAX_MISMATCH; el caso rounding (31,605 → 31,61) no produce problema. Con subtotal impreso distinto de la suma de líneas menos descuento: si el IVA cuadra con el subtotal impreso, solo hay SUBTOTAL_MISMATCH; si cuadra con la suma calculada pero no con el impreso, hay además TAX_MISMATCH. | definido |
| RF-27 | U | El caso total-mismatch produce exactamente TOTAL_MISMATCH. Con subtotal impreso distinto de la suma de líneas menos descuento y total igual a subtotal impreso más IVA impreso, no aparece TOTAL_MISMATCH; con un total que solo cuadra con la suma calculada, sí. | definido |
| RF-28 | U | En tax-mismatch no aparece TOTAL_MISMATCH; en total-mismatch no aparece TAX_MISMATCH. | definido |
| RF-29 | U | El caso credit-note no produce ningún problema. | definido |
| RF-30 | U | El caso clean-discount (500,00 − 50,00 = 450,00; IVA 94,50) no produce ningún problema. | definido |
| RF-31 | U | Un documento cuyo subtotal impreso no es la suma de líneas menos descuento produce SUBTOTAL_MISMATCH y, si su IVA cuadra con el subtotal impreso, no produce TAX_MISMATCH. | definido |
| RF-32 | U | El caso illegible produce exactamente ILLEGIBLE, con los campos ilegibles a null. | definido |
| RF-33 | U | El caso receipt produce exactamente NOT_AN_INVOICE, un tipo desconocido también y credit-note no. | definido |
| RF-34 | U | El caso foreign-currency produce exactamente UNSUPPORTED_CURRENCY. Una factura sin divisa produce MISSING_FIELD `currency` y no UNSUPPORTED_CURRENCY. | definido |
| RF-35 | INT | El caso clean-21 termina en LISTO_PARA_REVISAR. | definido |
| RF-36 | INT | Cada caso con problema del golden dataset termina en NECESITA_REVISION. | definido |
| RF-37 | INT | Tras clean-21, subir duplicate-exact crea un segundo documento en NECESITA_REVISION con DUPLICATE_OF apuntando al primero. Con coincidentes previos de igual y de distinto importe, el nuevo lleva DUPLICATE_OF y POSSIBLE_DUPLICATE_OF, cada uno apuntando al más antiguo de su grupo. | definido |
| RF-38 | INT | Tras clean-21, subir duplicate-conflict crea un documento en NECESITA_REVISION con POSSIBLE_DUPLICATE_OF apuntando al primero. Con el mismo NIF y número y sin total en el nuevo, en el existente o en ambos, también se registra POSSIBLE_DUPLICATE_OF y no DUPLICATE_OF. | definido |
| RF-39 | INT | Subir los casos limpios del golden dataset no produce marcas de duplicado; tampoco un documento sin NIF ni uno que solo coincide con un rechazado. | definido |
| RF-40 | INT | Reintentar la extracción de un documento no lo marca como duplicado de sí mismo. | definido |
| RF-41 | API | El detalle de duplicate-exact contiene el identificador de clean-21 y este se puede consultar; con dos enlaces, se pueden consultar los dos documentos. | definido |
| RF-42 | API | Un duplicado exacto se aprueba con motivo y pasa a APROBADO. | definido |
| RF-43 | API | Con documentos en cada estado, la cola devuelve solo los de esos dos estados. | definido |
| RF-44 | API | La entrada de un documento con problemas contiene todos esos datos con los valores esperados. | definido |
| RF-45 | API | Con más de 100 documentos, la cola los devuelve del más antiguo al más reciente, respeta límite y desplazamiento, da 50 sin límite, nunca más de 100 y filtra por estado. Un `status` inexistente, `limit` negativo, cero o no numérico y `offset` negativo o no numérico dan `400` `INVALID_REQUEST` sin lista; `limit=101` se recorta a 100. Un `status` existente ajeno a la cola, como APROBADO, da el mismo `400`, no una lista vacía. | definido |
| RF-46 | API | Tras aprobar o rechazar un documento, ya no aparece en la cola. | definido |
| RF-47 | API | El detalle de un documento aprobado contiene estado, campos, problemas, motivo y la auditoría completa en orden cronológico. | definido |
| RF-48 | API | Consultar, descargar o reintentar un identificador inexistente devuelve `404` `DOCUMENT_NOT_FOUND`. | definido |
| RF-49 | API | Aprobar clean-21, con y sin motivo, lo deja en APROBADO y lo registra en el historial. | definido |
| RF-50 | API | Aprobar total-mismatch con motivo lo deja en APROBADO y el historial contiene el motivo y TOTAL_MISMATCH. | definido |
| RF-51 | API | Aprobar un documento en NECESITA_REVISION sin motivo devuelve el error de motivo y el documento sigue en NECESITA_REVISION, con el intento en la auditoría. | definido |
| RF-52 | API | Rechazar con motivo un documento en LISTO_PARA_REVISAR, NECESITA_REVISION o ERROR_EXTRACCION lo deja en RECHAZADO con el motivo en el historial. | definido |
| RF-53 | API | Rechazar sin motivo un documento que admite el rechazo devuelve el error de motivo, el documento conserva su estado y el intento queda en la auditoría. | definido |
| RF-54 | API | Un motivo en blanco se trata como ausente; con 500 caracteres tras recortar se acepta y con 501 se rechaza y queda auditado. Sobre un documento que admite la decisión, un cuerpo de 16 384 bytes con un motivo válido se acepta; con 16 385, con un motivo válido, demasiado largo o ausente, da `400` `INVALID_REQUEST` (no `REASON_REQUIRED`) y el documento no cambia. | definido |
| RF-55 | API | Aprobar un documento ya rechazado devuelve el error de ya decidido, el documento sigue RECHAZADO con su motivo original y el historial contiene el intento; rechazarlo sin motivo o con un cuerpo no interpretable devuelve el mismo `409` y también se audita. | definido |
| RF-56 | API | Aprobar un documento en ERROR_EXTRACCION, con o sin motivo, devuelve un conflicto, no lo cambia y deja el intento en la auditoría. | definido |
| RF-57 | API | Aprobar un identificador inexistente devuelve el error de documento no encontrado. | definido |
| RF-58 | INT | Dos peticiones simultáneas, una de aprobar y otra de rechazar, dejan la primera confirmada; la segunda recibe conflicto y queda registrada como intento. Lo mismo con dos rechazos simultáneos de un documento en ERROR_EXTRACCION. La segunda con un cuerpo no válido o sin motivo recibe `DECISION_CONFLICT`. En ERROR_EXTRACCION, una aprobación simultánea con un rechazo que se confirma antes recibe `DOCUMENT_NOT_REVIEWABLE`. | definido |
| RF-59 | INT | Cada transición de un recorrido completo deja un registro con origen, destino, instante, evento y actor («cliente», «revisor» o «sistema»). | definido |
| RF-60 | INT | El registro de la transición de total-mismatch contiene TOTAL_MISMATCH; el de clean-21 contiene una lista vacía. | definido |
| RF-61 | INT | El registro de una aprobación y el de un rechazo contienen el motivo enviado. | definido |
| RF-62 | INT | Cada tipo de intento rechazado deja una entrada de intento y no cambia el estado ni el número de transiciones. Un intento con un motivo de 501 caracteres, sobre un estado que admite la decisión o que no la admite, lo guarda recortado a 500, con la anotación de recorte y la longitud original. Un intento con un cuerpo de más de 16 384 bytes queda registrado sin motivo ni longitud y con la anotación de que se superó el límite, tanto si recibe `400` como `409` (estado que no admite la decisión). | definido |
| RF-63 | API | El detalle devuelve la auditoría ordenada y no existe operación que modifique o borre un registro. | definido |
| RF-64 | INT | Si falla el registro de auditoría, el cambio de estado no se aplica y el documento conserva el estado anterior. | definido |
| RF-65 | INT | Tras llevar documentos a varios estados y reiniciar el sistema, todos los datos y el historial siguen igual. | definido |
| RF-66 | INT | Subir un fichero, reiniciar y volver a subirlo devuelve el mismo identificador. | definido |
| RF-67 | INT | Tras reiniciar, reintentar un documento en ERROR_EXTRACCION con intentos disponibles funciona sin volver a subir el fichero. | definido |
| RF-68 | API | Cada error del contrato devuelve un código estable y un mensaje no vacío y en español, incluidos un fallo interno provocado (`500` `INTERNAL_ERROR`), una ruta inexistente (`404` `ROUTE_NOT_FOUND`) y un método no admitido (`405` `METHOD_NOT_ALLOWED`). | definido |
| RF-69 | API | Descargar el fichero de un documento devuelve los mismos bytes que se subieron. | definido |
| RF-70 | INT | Tras tres fallos completados, un reintento da conflicto auditado y el documento admite rechazo; un intento interrumpido por un reinicio o por un fallo interno no cuenta. | definido |
| RF-71 | INT | Tras reiniciar con documentos en RECIBIDO y en EXTRAYENDO, quedan en ERROR_EXTRACCION y admiten reintento. | definido |
| RF-72 | INT | Varias subidas simultáneas del mismo fichero dejan un único documento. | definido |
| RF-73 | INT | Dos subidas simultáneas de la misma factura en ficheros distintos crean dos documentos y solo el segundo confirmado queda marcado. | definido |
| RF-74 | API | Los problemas llegan como objetos con código, campo cuando aplica y documento relacionado en duplicados. | definido |
| RF-75 | U | Un fichero legible no registrado devuelve la extracción limpia genérica; uno ilegible termina en error de extracción. | definido |
| RF-76 | API | El listado por estado va del más antiguo al más reciente, respeta límite y desplazamiento, devuelve 50 sin límite y nunca más de 100. Un `status` inexistente, `limit` negativo, cero o no numérico y `offset` negativo o no numérico dan `400` `INVALID_REQUEST` sin lista; `limit=101` se recorta a 100. | definido |
| RF-77 | U | Una línea cuyo importe no es cantidad por precio unitario redondeado produce LINE_AMOUNT_MISMATCH con el campo; el caso rounding no. | definido |
| RF-78 | U | Sin subtotal, tipo o importe de IVA o total, sin cantidad, precio o importe de una línea, o con el descuento a null, no se ejecuta la validación que usa el dato ausente ni se registra su código; queda solo el problema de ausencia (o ILLEGIBLE o NOT_AN_INVOICE cuando lo suprimen). | definido |
| RF-79 | U | Una factura con fecha de emisión 31/02/2026 produce INVALID_ISSUE_DATE con issueDate null, sin MISSING_ISSUE_DATE, MISSING_FIELD ni FUTURE_DATE. | definido |
| RF-80 | INT | Si falla el registro del resultado de la extracción, o el paso a EXTRAYENDO en la subida, la respuesta es `500` `INTERNAL_ERROR` y el documento queda en ERROR_EXTRACCION, con actor «sistema» en el historial, sin contar intento y admitiendo reintento. Si tampoco puede registrarse el paso a ERROR_EXTRACCION, pasa a él al reiniciar. En ese caso, la subida idéntica y el detalle dan `INTERNAL_ERROR` y la cola y los listados no lo incluyen. Aparte, si en un reintento falla el paso a EXTRAYENDO, la respuesta es `500` `INTERNAL_ERROR` y el documento no cambia. | definido |

## 8. Preguntas

Las preguntas PA-01 a PA-35, PA-37 a PA-39 y PA-42 a PA-53 están **resueltas** y no queda ninguna abierta en esta especificación. Cada decisión consta en la tabla de la sección 2; las opciones que se valoraron quedan en el historial de git o en el documento de diseño (`docs/design/first-vertical-slice.md`). PA-42 y PA-43 se plantearon en el documento de diseño y constan aquí porque fijan comportamiento observable (el límite del cuerpo al aprobar o rechazar y su auditoría). PA-36, PA-40 y PA-41 no figuran aquí porque son preguntas del documento de diseño.

| Pregunta | Tema | Consta en |
|---|---|---|
| PA-01 | Tipos de fichero aceptados | D10 |
| PA-02 | Tamaño máximo del fichero | D23 |
| PA-03 | Fichero vacío o corrupto de un tipo permitido | D24 |
| PA-04 | Extracción síncrona o asíncrona: qué devuelve la subida y cómo se observa un documento en curso | D9, D38, D46 |
| PA-05 | Cómo produce el extractor simulado cada escenario de forma determinista | D11, D34 |
| PA-06 | Reintento de extracción: límite, intentos y determinismo | D11, D36 |
| PA-07 | Campos obligatorios frente a la lista cerrada de códigos | D12, D21, D22, D43 |
| PA-08 | Qué tipos de documento disparan NOT_AN_INVOICE | D25 |
| PA-09 | Contra qué fecha se juzga FUTURE_DATE en producción | D19, D39 |
| PA-10 | Contra qué documentos se comparan los duplicados | D15, D37 |
| PA-11 | Identidad del emisor y definición de «importe» en duplicados | D14 |
| PA-12 | Repetición del mismo fichero cuando el documento ya está decidido o en error | D16 |
| PA-13 | Subidas simultáneas del mismo fichero o de la misma factura | D26 |
| PA-14 | Aprobar y rechazar a la vez el mismo documento | D27 |
| PA-15 | Motivo al aprobar un documento limpio (LISTO_PARA_REVISAR) | D13 |
| PA-16 | Formato y límites del motivo | D28 |
| PA-17 | Decidir o reintentar sobre estados no decidibles, y decisiones inválidas | D29, D44 |
| PA-18 | Qué se registra como actor sin usuarios | D17 |
| PA-19 | Cómo se consulta la auditoría | D30 |
| PA-20 | Disponibilidad del fichero original tras la subida | D31 |
| PA-21 | Representación de los problemas con enlace en la API | D32 |
| PA-22 | Orden, paginación y filtros de la cola | D33, D45 |
| PA-23 | Rastro de las subidas rechazadas | D20 |
| PA-24 | ¿El reintento de extracción vuelve a comprobar duplicados? | D18 |
| PA-25 | Alcance del extractor simulado: los 20 casos del golden dataset o un subconjunto | D11, D35 |
| PA-26 | Cómo se rechaza un documento en error de extracción | D40 |
| PA-27 | Fichero corrupto no registrado en el extractor simulado | D41 |
| PA-28 | Reinicio durante un intento de extracción | D42 |
| PA-29 | Rechazo sin motivo sobre un documento que no admite la decisión | D48 |
| PA-30 | Motivo demasiado largo en el registro de un intento | D51 |
| PA-31 | Datos ausentes en una línea y descuento a null | D60 |
| PA-32 | Base que usa TOTAL_MISMATCH | D61 |
| PA-33 | Cola de revisión con un `status` ajeno a ella | D62 |
| PA-34 | Duplicado cuando falta el total | D63 |
| PA-35 | Coincidencias a la vez de igual y de distinto importe | D64 |
| PA-37 | Códigos de error para fallo interno, ruta inexistente y método no admitido | D65 |
| PA-38 | Unidad de «10 MB» | D66 |
| PA-39 | Fecha de emisión impresa imposible | D67 |
| PA-42 | Tamaño máximo del cuerpo al aprobar o rechazar | D68 |
| PA-43 | Auditoría y respuesta cuando el cuerpo supera el límite | D68 |
| PA-44 | Decisiones simultáneas sobre un documento en error de extracción | D69 |
| PA-45 | Problemas de una factura sin divisa | D70 |
| PA-46 | Documento en curso tras un fallo interno sin reinicio | D71 |
| PA-47 | Orden de validación del fichero | D72 |
| PA-48 | Aprobación simultánea con un rechazo en error de extracción | D73 |
| PA-49 | Segunda decisión simultánea con un cuerpo no válido | D74 |
| PA-50 | Visibilidad de un documento cuyo paso a error no se puede registrar | D75 |
| PA-51 | Qué cuenta el número de intento | D76 |
| PA-52 | Excepción inesperada del extractor | D77 |
| PA-53 | Cómo se determina el tipo del fichero | D78 |

### Preguntas abiertas

Ninguna.

## 9. Decisiones de diseño posteriores

Esta especificación no las toma; quedan para la fase de diseño y no condicionan los requisitos:

- Producto y modelo de persistencia de documentos y auditoría.
- Dónde y cómo se almacena el fichero original (debe permitir la descarga, D31).
- Cómo se reconoce que dos ficheros tienen el mismo contenido (condiciona PA-05, PA-12 y PA-13 solo en cómo se garantiza).
- Mecanismo que garantiza las invariantes de concurrencia (PA-13, PA-14).
- Formato de los identificadores de documento.
- Librerías y frameworks.
