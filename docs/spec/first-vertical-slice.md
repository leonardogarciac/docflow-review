# Especificación del primer corte vertical

> **Estado:** borrador para revisión. **Fecha:** 2026-12-20. Solo documentación: esta especificación no implica código ni elige tecnología.

## 1. Propósito y alcance

Primer corte vertical de DocFlow Review: un documento entra por la API, se extrae con un **extractor simulado determinista** tras una interfaz, aparece en la **cola de revisión** y un revisor lo **aprueba o rechaza** (con motivo según D13).

**Dentro:** subida de un fichero con validación de tipo y tamaño; extracción simulada; validaciones de campos obligatorios, cuadre de importes y duplicados; cola de revisión con detalle; aprobar o rechazar, con motivo obligatorio salvo al aprobar un documento en LISTO_PARA_REVISAR; auditoría de transiciones; persistencia (el documento sobrevive entre la subida y la revisión).

**Fuera:** organizaciones, usuarios, roles, autenticación, extracción real, exportación, archivado, borrado, corrección manual de campos e interfaz web.

### Referencias y convenciones

- La semántica de los problemas y los importes reutiliza **tal cual** las convenciones del conjunto dorado (`src/test/resources/golden/`, su `README.md` y su `manifest.json`): los códigos de problema exactos, importes y `taxRate` como cadenas decimales con `taxRate` en porcentaje, redondeo HALF_UP al céntimo, descuento restado antes de impuestos, campo ausente a `null`, y fecha ambigua sin asumir locale (`AMBIGUOUS_DATE`). La única adición es el código genérico `MISSING_FIELD` (D12).
- Los requisitos usan las plantillas EARS: *Ubicuo* («El sistema deberá…»), *Evento* («Cuando…»), *Estado* («Mientras…») y *No deseado* («Si…, entonces…»).
- **⏳ Pendiente de PA-nn** marca un requisito cuyo comportamiento depende de una pregunta abierta (sección 8). Mientras no se responda, ese requisito no está cerrado y su test de la sección 7 queda pendiente. Las preguntas resueltas se indican como tales en la sección 8; ninguna de las demás se ha resuelto en el cuerpo de esta especificación.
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
| D12 | Código genérico `MISSING_FIELD`, con el campo afectado, para cualquier campo obligatorio ausente sin código específico. Los códigos del conjunto dorado no cambian (PA-07). | RF-18 |
| D13 | El motivo es opcional al aprobar desde LISTO_PARA_REVISAR y obligatorio al rechazar y al aprobar desde NECESITA_REVISION (PA-15). | RF-49 a RF-53, RF-61 |
| D14 | En duplicados, el emisor se identifica por el NIF normalizado (sin separadores, en mayúsculas) y el importe es el total. Sin NIF no se evalúa duplicado (PA-11). | RF-37, RF-38, RF-39 |
| D15 | Los duplicados se comparan contra documentos en revisión o aprobados; no contra rechazados ni en error de extracción (PA-10). | RF-37, RF-38, RF-39 |
| D16 | Reenviar el mismo fichero exacto de un documento en estado final devuelve ese documento, en su estado final, con `200`, sin crear otro ni reabrirlo (PA-12). | RF-06 |
| D17 | El actor en la auditoría es solo el rol, «revisor» o «sistema», sin identificador libre del cliente (PA-18). | RF-59 |
| D18 | El reintento de extracción vuelve a comprobar duplicados (PA-24). | RF-17 |
| D19 | `FUTURE_DATE` se juzga contra la fecha actual del sistema en el momento de la extracción. La fecha de referencia fija es solo del conjunto dorado (PA-09). | RF-25 |
| D20 | Un fichero rechazado en la subida no se audita, porque no crea documento; queda como error de cliente en el registro de la aplicación (PA-23). | RF-02, RF-03, RF-04 |

## 3. Requisitos

### 3.1 Subida de ficheros

- **RF-01** *(Evento)* Cuando un cliente envía un fichero de un tipo permitido y de tamaño no superior al máximo, el sistema deberá crear un documento, registrar su recepción con estado RECIBIDO, extraerlo y validarlo antes de responder y devolver `201` con el documento y su identificador. Los tipos permitidos son PDF e imagen (PNG, JPEG). El cliente no puede asumir que el estado recibido en la respuesta de la subida sea el estado final para siempre. ⏳ *Pendiente de PA-02.*
- **RF-02** *(No deseado)* Si el tipo del fichero enviado no está entre los permitidos, entonces el sistema deberá rechazar la petición indicando que el tipo no se admite y no deberá crear ningún documento. El rechazo no se audita: queda como error de cliente en el registro de la aplicación.
- **RF-03** *(No deseado)* Si el tamaño del fichero enviado supera el máximo, entonces el sistema deberá rechazar la petición indicando que el fichero es demasiado grande y no deberá crear ningún documento. El rechazo no se audita: queda como error de cliente en el registro de la aplicación. ⏳ *Pendiente de PA-02.*
- **RF-04** *(No deseado)* Si la petición de subida no incluye ningún fichero, entonces el sistema deberá rechazarla indicando que falta el fichero y no deberá crear ningún documento. El rechazo no se audita: queda como error de cliente en el registro de la aplicación.
- **RF-05** *(No deseado)* Si el fichero enviado está vacío o su contenido está corrupto, entonces el sistema deberá comportarse según se decida en la pregunta abierta indicada. ⏳ *Pendiente de PA-03.*
- **RF-06** *(Evento)* Cuando un cliente envía un fichero cuyo contenido es idéntico, byte a byte, al de un documento ya creado, el sistema deberá devolver `200` con ese documento existente, sin crear otro y sin modificar su estado ni su historial; si está en un estado final, lo devuelve en ese estado y no lo reabre. ⏳ *Pendiente de PA-13.*
- **RF-07** *(Evento)* Cuando un cliente envía un fichero cuyo contenido difiere del de todos los documentos existentes aunque corresponda a la misma factura, el sistema deberá crear un documento nuevo, sujeto a la detección de duplicados de negocio.
### 3.2 Extracción

- **RF-08** *(Evento)* Cuando un documento se ha registrado en RECIBIDO, el sistema deberá iniciar su extracción y registrar el paso a EXTRAYENDO. La extracción es síncrona: se completa antes de responder a la subida.
- **RF-09** *(Ubicuo)* El sistema deberá registrar RECIBIDO y EXTRAYENDO en el modelo y en la auditoría, sin ofrecerlos como estados observables en curso, y no deberá incluir en la cola de revisión un documento en ninguno de los dos.
- **RF-10** *(Evento)* Cuando la extracción de un documento se completa, el sistema deberá registrar los campos extraídos (tipo de documento, emisor, cliente, número de factura, fecha de emisión, divisa, líneas, descuento, base imponible, tipo de IVA, IVA y total), con los campos ausentes a null y sin inventar ningún valor.
- **RF-11** *(Ubicuo)* El sistema deberá representar los importes, las cantidades y los precios unitarios como cadenas decimales con punto, y el tipo de IVA como porcentaje ("21", no 0,21).
- **RF-12** *(Ubicuo)* El extractor simulado deberá devolver siempre el mismo resultado ante el mismo contenido de fichero (y el mismo número de intento). El escenario se reconoce por el contenido del fichero en un registro de escenarios. El registro es andamiaje del piloto y desaparece con el extractor real.
- **RF-13** *(Ubicuo)* El extractor simulado deberá poder producir, mediante el registro de escenarios y de forma reproducible, un resultado que lleve un documento a cada uno de los estados LISTO_PARA_REVISAR, NECESITA_REVISION y ERROR_EXTRACCION, y cada uno de los códigos de problema. El registro deberá incluir un escenario de fallo total y otro que falla en el primer intento y responde en el reintento.
- **RF-14** *(No deseado)* Si la extracción de un documento falla por completo, entonces el sistema deberá conservar el documento, registrar su paso a ERROR_EXTRACCION con la causa del fallo y no incluirlo en la cola de revisión.
- **RF-15** *(Estado)* Mientras un documento esté en ERROR_EXTRACCION, el sistema deberá mostrarlo al consultarlo por identificador y al listar documentos por ese estado.
- **RF-16** *(Evento)* Cuando se solicita el reintento de la extracción de un documento en ERROR_EXTRACCION, el sistema deberá registrar el paso a EXTRAYENDO y repetir la extracción.
- **RF-17** *(Evento)* Cuando se completa un reintento de extracción, el sistema deberá ejecutar las validaciones sobre el nuevo resultado y volver a comprobar los duplicados.
- **RF-18** *(No deseado)* Si la extracción devuelve algunos campos a null sin fallo total, entonces el sistema deberá tratar la ausencia como problema detectado y enviar el documento a NECESITA_REVISION, sin pasar por ERROR_EXTRACCION. Para cualquier campo obligatorio ausente sin código específico, el problema es MISSING_FIELD con el campo afectado.
### 3.3 Validaciones

- **RF-19** *(Evento)* Cuando la extracción de un documento se completa, el sistema deberá ejecutar todas las validaciones y registrar todos los problemas detectados, no solo el primero.
- **RF-20** *(No deseado)* Si el emisor extraído no tiene NIF, entonces el sistema deberá registrar el problema MISSING_ISSUER_TAX_ID.
- **RF-21** *(No deseado)* Si el documento extraído no tiene número de factura, entonces el sistema deberá registrar el problema MISSING_INVOICE_NUMBER.
- **RF-22** *(No deseado)* Si el documento extraído no tiene fecha de emisión, entonces el sistema deberá registrar el problema MISSING_ISSUE_DATE.
- **RF-23** *(No deseado)* Si el documento contiene una fecha de emisión que admite más de una interpretación, entonces el sistema deberá registrar el problema AMBIGUOUS_DATE, dejar la fecha de emisión a null y no registrar además MISSING_ISSUE_DATE.
- **RF-24** *(Ubicuo)* El sistema no deberá asumir el locale ni el formato de una fecha: solo deberá convertir a una fecha ISO una fecha que el propio documento haga inequívoca.
- **RF-25** *(No deseado)* Si la fecha de emisión es posterior a la fecha actual del sistema en el momento de la extracción, entonces el sistema deberá registrar el problema FUTURE_DATE. La fecha de referencia fija es solo del conjunto dorado.
- **RF-26** *(No deseado)* Si el IVA indicado no es igual a la base imponible multiplicada por el tipo y dividida entre 100, redondeado al céntimo con los medios céntimos hacia arriba, entonces el sistema deberá registrar el problema TAX_MISMATCH.
- **RF-27** *(No deseado)* Si el total indicado no es igual a la base imponible más el IVA indicado, entonces el sistema deberá registrar el problema TOTAL_MISMATCH.
- **RF-28** *(Ubicuo)* El sistema no deberá registrar TOTAL_MISMATCH cuando el total indicado es la base imponible más el IVA indicado, aunque el IVA indicado sea incorrecto.
- **RF-29** *(Ubicuo)* El sistema deberá aplicar las mismas reglas de cuadre a los importes negativos de una factura rectificativa, con el tipo de IVA positivo.
- **RF-30** *(Ubicuo)* El sistema deberá tomar como base imponible la suma de los importes de línea menos el descuento, restado antes de impuestos, y calcular el IVA sobre esa base.
- **RF-31** *(No deseado)* Si la base imponible indicada no es la suma de los importes de línea menos el descuento, o el importe de una línea no es cantidad por precio unitario redondeado al céntimo, entonces el sistema deberá comportarse según se decida en la pregunta abierta indicada. ⏳ *Pendiente de PA-07 (solo las discrepancias de línea y base, sin decidir).*
- **RF-32** *(No deseado)* Si campos clave del documento no pueden leerse, entonces el sistema deberá registrar el problema ILLEGIBLE, dejar a null los campos ilegibles y no registrar además problemas de campo ausente por ellos.
- **RF-33** *(No deseado)* Si el documento no es una factura ni una rectificativa, entonces el sistema deberá registrar el problema NOT_AN_INVOICE y no registrar además problemas por los datos propios de una factura que el documento no tiene. ⏳ *Pendiente de PA-08.*
- **RF-34** *(No deseado)* Si la divisa del documento no es EUR, entonces el sistema deberá registrar el problema UNSUPPORTED_CURRENCY.
- **RF-35** *(Evento)* Cuando la validación de un documento termina sin ningún problema, el sistema deberá registrar el paso a LISTO_PARA_REVISAR.
- **RF-36** *(Evento)* Cuando la validación de un documento detecta al menos un problema, el sistema deberá registrar el paso a NECESITA_REVISION y no a LISTO_PARA_REVISAR.
### 3.4 Detección de duplicados

- **RF-37** *(No deseado)* Si un documento tiene el mismo emisor, el mismo número de factura y el mismo importe que un documento en LISTO_PARA_REVISAR, NECESITA_REVISION o APROBADO, entonces el sistema deberá crearlo igualmente, registrar el problema DUPLICATE_OF con el identificador del documento existente y enviarlo a NECESITA_REVISION. El emisor se identifica por su NIF normalizado (sin separadores, en mayúsculas) y el importe es el total; sin NIF no se evalúa duplicado. ⏳ *Pendiente de PA-21.*
- **RF-38** *(No deseado)* Si un documento tiene el mismo emisor y el mismo número de factura que un documento en LISTO_PARA_REVISAR, NECESITA_REVISION o APROBADO pero un importe distinto, entonces el sistema deberá crearlo, registrar el problema POSSIBLE_DUPLICATE_OF con el identificador del documento en conflicto y enviarlo a NECESITA_REVISION. El emisor se identifica por su NIF normalizado (sin separadores, en mayúsculas) y el importe es el total; sin NIF no se evalúa duplicado. ⏳ *Pendiente de PA-21.*
- **RF-39** *(Ubicuo)* El sistema no deberá marcar como duplicado un documento cuyo NIF de emisor normalizado o cuyo número de factura difieren de los de todos los documentos en LISTO_PARA_REVISAR, NECESITA_REVISION o APROBADO, ni evaluar duplicado si el documento no tiene NIF de emisor. Los documentos RECHAZADO o en ERROR_EXTRACCION no cuentan.
- **RF-40** *(Ubicuo)* El sistema no deberá marcar un documento como duplicado de sí mismo.
- **RF-41** *(Ubicuo)* El detalle de un documento marcado como duplicado o posible duplicado deberá permitir llegar al documento enlazado mediante su identificador. ⏳ *Pendiente de PA-21.*
- **RF-42** *(Ubicuo)* Un documento marcado como duplicado deberá poder aprobarse o rechazarse con las mismas reglas que cualquier otro documento en revisión.
### 3.5 Cola de revisión y detalle

- **RF-43** *(Ubicuo)* La cola de revisión deberá contener exactamente los documentos en LISTO_PARA_REVISAR y NECESITA_REVISION.
- **RF-44** *(Ubicuo)* Cada entrada de la cola deberá mostrar el identificador, el estado, el nombre del fichero original, el emisor, el número de factura, el total, los problemas detectados y el instante de recepción.
- **RF-45** *(Ubicuo)* La cola deberá devolverse con el orden, la paginación y los filtros que se decidan en la pregunta abierta indicada. ⏳ *Pendiente de PA-22.*
- **RF-46** *(Evento)* Cuando un documento sale de LISTO_PARA_REVISAR o NECESITA_REVISION por una decisión, el sistema deberá dejar de mostrarlo en la cola.
- **RF-47** *(Evento)* Cuando se consulta el detalle de un documento, el sistema deberá mostrar su estado, los campos extraídos, los problemas detectados con sus enlaces y su historial de transiciones. ⏳ *Pendiente de PA-19.*
- **RF-48** *(No deseado)* Si se consulta un documento cuyo identificador no existe, entonces el sistema deberá responder con un error de documento no encontrado.
### 3.6 Decisión del revisor

- **RF-49** *(Evento)* Cuando un revisor aprueba un documento en LISTO_PARA_REVISAR, indicando o no un motivo, el sistema deberá registrar el paso a APROBADO.
- **RF-50** *(Evento)* Cuando un revisor aprueba un documento en NECESITA_REVISION indicando un motivo, el sistema deberá registrar el paso a APROBADO con el motivo y los problemas que tenía el documento.
- **RF-51** *(No deseado)* Si un revisor intenta aprobar un documento en NECESITA_REVISION sin indicar un motivo, entonces el sistema deberá rechazar la petición con un error de motivo obligatorio y no deberá modificar el documento. ⏳ *Pendiente de PA-16.*
- **RF-52** *(Evento)* Cuando un revisor rechaza un documento en LISTO_PARA_REVISAR o NECESITA_REVISION indicando un motivo, el sistema deberá registrar el paso a RECHAZADO con el motivo.
- **RF-53** *(No deseado)* Si un revisor intenta rechazar un documento sin indicar un motivo, entonces el sistema deberá rechazar la petición con un error de motivo obligatorio y no deberá modificar el documento. ⏳ *Pendiente de PA-16.*
- **RF-54** *(Ubicuo)* El sistema deberá tratar como ausente un motivo formado solo por espacios en blanco y aplicar los límites de longitud que se decidan en la pregunta abierta indicada. ⏳ *Pendiente de PA-16.*
- **RF-55** *(No deseado)* Si un revisor intenta aprobar o rechazar un documento en APROBADO o RECHAZADO, entonces el sistema deberá responder con un error de documento ya decidido, no deberá modificar el documento ni su decisión anterior y deberá registrar el intento en la auditoría.
- **RF-56** *(No deseado)* Si se intenta aprobar o rechazar un documento en RECIBIDO, EXTRAYENDO o ERROR_EXTRACCION, entonces el sistema deberá responder con un error de documento no revisable y no deberá modificar el documento. ⏳ *Pendiente de PA-17.*
- **RF-57** *(No deseado)* Si se intenta decidir sobre un documento cuyo identificador no existe, entonces el sistema deberá responder con un error de documento no encontrado.
- **RF-58** *(No deseado)* Si dos decisiones sobre el mismo documento llegan a la vez, entonces el sistema deberá comportarse según se decida en la pregunta abierta indicada y, en cualquier caso, el documento deberá terminar en un único estado final con una única transición de decisión registrada. ⏳ *Pendiente de PA-14.*
### 3.7 Auditoría

- **RF-59** *(Evento)* Cuando un documento cambia de estado, el sistema deberá registrar el documento, el estado de origen, el estado de destino, el instante, el evento que lo causó y el actor que lo provocó. El actor es solo el rol, «revisor» o «sistema», sin identificador libre del cliente.
- **RF-60** *(Evento)* Cuando un documento pasa a LISTO_PARA_REVISAR o a NECESITA_REVISION, el sistema deberá registrar en la auditoría el resultado de las validaciones, con la lista de códigos de problema (vacía si no hay).
- **RF-61** *(Evento)* Cuando un revisor aprueba o rechaza un documento, el sistema deberá registrar en la auditoría el motivo indicado, cuando lo haya.
- **RF-62** *(Evento)* Cuando se intenta decidir un documento ya decidido, el sistema deberá registrar el intento en la auditoría con la decisión intentada, el motivo recibido, el instante y el estado actual, sin tratarlo como una transición.
- **RF-63** *(Ubicuo)* Los registros de auditoría deberán mostrarse en orden cronológico y no deberán poder modificarse ni eliminarse mediante la API. ⏳ *Pendiente de PA-19.*
- **RF-64** *(Ubicuo)* El sistema no deberá cambiar el estado de un documento sin registrar su transición, ni registrar una transición sin cambiar el estado.
### 3.8 Persistencia y errores

- **RF-65** *(Ubicuo)* Los documentos, sus campos extraídos, sus problemas, sus estados, sus decisiones y su auditoría deberán conservarse entre la subida y la revisión, incluso tras reiniciar el sistema.
- **RF-66** *(Evento)* Cuando tras un reinicio del sistema se envía un fichero idéntico a uno ya recibido, el sistema deberá devolver el documento existente sin crear otro.
- **RF-67** *(Ubicuo)* El sistema deberá permitir el reintento de extracción de un documento en ERROR_EXTRACCION, incluso tras un reinicio, con el tratamiento del fichero original que se decida en la pregunta abierta indicada. ⏳ *Pendiente de PA-20.*
- **RF-68** *(Ubicuo)* Toda respuesta de error deberá incluir un código de error estable y un mensaje en español.

## 4. Estados y transiciones

```mermaid
stateDiagram-v2
    [*] --> RECIBIDO
    RECIBIDO --> EXTRAYENDO
    EXTRAYENDO --> LISTO_PARA_REVISAR: sin problemas
    EXTRAYENDO --> NECESITA_REVISION: con problemas
    EXTRAYENDO --> ERROR_EXTRACCION: fallo total
    ERROR_EXTRACCION --> EXTRAYENDO: reintento
    LISTO_PARA_REVISAR --> APROBADO
    LISTO_PARA_REVISAR --> RECHAZADO
    NECESITA_REVISION --> APROBADO: motivo obligatorio
    NECESITA_REVISION --> RECHAZADO: motivo obligatorio
    APROBADO --> [*]
    RECHAZADO --> [*]
```

Estados finales: `APROBADO` y `RECHAZADO`. `ERROR_EXTRACCION` no es final porque admite reintento. Como no hay usuarios ni roles, «quién» es el rol funcional que provoca el evento (cliente de la API, revisor, sistema), sin identidad; como actor la auditoría registra solo «revisor» o «sistema» (D17).

### 4.1 Transiciones

| Id | Origen | Evento | Destino | Quién | Se registra en auditoría | Requisitos |
|---|---|---|---|---|---|---|
| T-01 | — (no existe) | Recepción de un fichero válido cuyo contenido no existe | RECIBIDO | Cliente de la API | Documento, nombre, tipo y tamaño del fichero, instante | RF-01 |
| T-02 | RECIBIDO | Inicio de la extracción (dentro de la petición de subida) | EXTRAYENDO | Sistema | Número de intento (1) | RF-08 |
| T-03 | EXTRAYENDO | Extracción completa sin problemas | LISTO_PARA_REVISAR | Sistema | Resultado de validación: lista de problemas vacía | RF-35, RF-60 |
| T-04 | EXTRAYENDO | Extracción completa con al menos un problema | NECESITA_REVISION | Sistema | Resultado de validación: códigos de problema y enlaces a documentos relacionados | RF-36, RF-60 |
| T-05 | EXTRAYENDO | Fallo total de la extracción | ERROR_EXTRACCION | Sistema | Causa del fallo y número de intento | RF-14 |
| T-06 | ERROR_EXTRACCION | Solicitud de reintento | EXTRAYENDO | Cliente de la API | Número de intento | RF-16 |
| T-07 | LISTO_PARA_REVISAR | Aprobación | APROBADO | Revisor | Motivo (opcional) | RF-49, RF-61 |
| T-08 | LISTO_PARA_REVISAR | Rechazo con motivo | RECHAZADO | Revisor | Motivo (obligatorio) | RF-52, RF-61 |
| T-09 | NECESITA_REVISION | Aprobación con motivo | APROBADO | Revisor | Motivo (obligatorio) y problemas que tenía el documento | RF-50, RF-61 |
| T-10 | NECESITA_REVISION | Rechazo con motivo | RECHAZADO | Revisor | Motivo (obligatorio) y problemas que tenía el documento | RF-52, RF-61 |

En todas las transiciones se registran además el documento, el estado de origen y de destino, el instante, el evento y el actor (RF-59).

### 4.2 Eventos que no producen transición

| Id | Estado | Evento | Resultado | Auditoría | Requisitos |
|---|---|---|---|---|---|
| E-01 | APROBADO, RECHAZADO | Aprobar o rechazar | Error de documento ya decidido; nada cambia | Se registra el intento (decisión intentada, motivo, instante, estado actual) | RF-55, RF-62 |
| E-02 | LISTO_PARA_REVISAR, NECESITA_REVISION | Aprobar o rechazar sin motivo donde es obligatorio | Error de motivo obligatorio; nada cambia | ⏳ PA-17 | RF-51, RF-53 |
| E-03 | RECIBIDO, EXTRAYENDO, ERROR_EXTRACCION | Aprobar o rechazar | Error de documento no revisable; nada cambia | ⏳ PA-17 | RF-56 |
| E-04 | Cualquiera salvo ERROR_EXTRACCION | Solicitar reintento de extracción | Error; nada cambia | ⏳ PA-17 | RF-16 |
| E-05 | Cualquiera | Subir un fichero de contenido idéntico a uno existente | Se devuelve el documento existente con `200`, también si está en estado final; no se reabre | Sin registro: no hay transición | RF-06 |
| E-06 | — (no existe) | Subir un fichero no válido | Error; no se crea documento | Sin auditoría; error de cliente en el registro de la aplicación | RF-02, RF-03, RF-04, RF-05 |

## 5. Contrato de API propuesto

Propuesta de contrato; los puntos que dependen de una pregunta abierta están marcados. Los importes, cantidades y tipos son cadenas decimales con punto y `taxRate` es un porcentaje (`"21"`), igual que en el conjunto dorado. Los instantes van en ISO 8601 UTC. Los identificadores de documento son opacos.

### 5.1 Operaciones

| Id | Operación | Entrada | Salida correcta | Requisitos |
|---|---|---|---|---|
| O-1 | `POST /documents` — subir un documento | Petición `multipart/form-data` con la parte `file` (PDF o imagen). | Primera subida: `201 Created` con el documento ya extraído y validado. Repetición idempotente del mismo contenido: `200 OK` con el documento existente en su estado actual y la marca `alreadyExisted: true`. El cliente no puede asumir que el estado de la respuesta sea el final para siempre. | RF-01 a RF-07 |
| O-2 | `GET /documents/{id}` — detalle | Identificador del documento. | `200` con el documento completo (sección 5.2). | RF-47, RF-48, RF-09 |
| O-3 | `GET /documents?status=` — listar documentos por estado | Estado opcional; paginación ⏳ PA-22. | `200` con la lista de documentos en resumen; con `status=ERROR_EXTRACCION` muestra los fallidos. | RF-15, RF-09 |
| O-4 | `GET /review-queue` — cola de revisión | Paginación y orden ⏳ PA-22. | `200` con los documentos en LISTO_PARA_REVISAR y NECESITA_REVISION, en resumen. | RF-43 a RF-46 |
| O-5 | `POST /documents/{id}/approval` — aprobar | `{"reason": "…"}`; obligatorio si el documento está en NECESITA_REVISION; opcional en LISTO_PARA_REVISAR; formato ⏳ PA-16. | `200` con el documento en APROBADO. | RF-49 a RF-51 |
| O-6 | `POST /documents/{id}/rejection` — rechazar | `{"reason": "…"}` obligatorio. | `200` con el documento en RECHAZADO. | RF-52 a RF-54 |
| O-7 | `POST /documents/{id}/extraction-retries` — reintentar la extracción | Identificador del documento (sin cuerpo). | `200` con el documento tras el reintento (extracción síncrona). | RF-16, RF-17 |

### 5.2 Representación de un documento

```json
{
  "id": "<identificador opaco>",
  "status": "NECESITA_REVISION",
  "file": { "name": "total-mismatch.pdf", "contentType": "application/pdf", "sizeBytes": 1234 },
  "receivedAt": "2026-12-20T13:00:00Z",
  "extraction": { "...": "mismo esquema que expected.json del conjunto dorado, sin expectedIssues" },
  "issues": ["TOTAL_MISMATCH", "POSSIBLE_DUPLICATE_OF:<id>"],
  "decision": { "outcome": "APROBADO", "reason": "…", "decidedAt": "…" },
  "history": [ { "type": "TRANSITION", "from": "EXTRAYENDO", "to": "NECESITA_REVISION", "at": "…", "event": "…", "actor": "SISTEMA", "issues": ["TOTAL_MISMATCH"] } ]
}
```

- `extraction` es `null` mientras no hay extracción completada o si fue un fallo total.
- `decision` es `null` mientras el documento no está decidido.
- `issues` usa provisionalmente la forma compuesta del conjunto dorado (`DUPLICATE_OF:<id>`); la forma definitiva depende de ⏳ PA-21.
- `history` incluye transiciones y, con `type: "ATTEMPT"`, los intentos fallidos de decisión (RF-62); su ubicación en el detalle depende de ⏳ PA-19; `actor` es solo el rol, revisor o sistema.
- `file.contentType` depende de los tipos permitidos (PDF e imagen).

### 5.3 Errores

Toda respuesta de error tiene la forma `{"code": "…", "message": "…en español…"}` (RF-68).

| Código | Estado HTTP | Cuándo | Requisitos |
|---|---|---|---|
| `FILE_MISSING` | 400 | La subida no incluye fichero. | RF-04 |
| `FILE_TYPE_NOT_ALLOWED` | 415 | Tipo de fichero no permitido. | RF-02 |
| `FILE_TOO_LARGE` | 413 | Tamaño superior al máximo (⏳ PA-02). | RF-03 |
| `FILE_INVALID` | 400 | Fichero vacío o corrupto (⏳ PA-03: si se rechaza en la subida). | RF-05 |
| `DOCUMENT_NOT_FOUND` | 404 | El identificador no existe. | RF-48, RF-57 |
| `REASON_REQUIRED` | 400 | Falta el motivo donde es obligatorio, o es inválido (⏳ PA-16). | RF-51, RF-53, RF-54 |
| `DOCUMENT_ALREADY_DECIDED` | 409 | Decisión sobre un documento APROBADO o RECHAZADO. | RF-55 |
| `DOCUMENT_NOT_REVIEWABLE` | 409 | Decisión sobre un documento en RECIBIDO, EXTRAYENDO o ERROR_EXTRACCION (⏳ PA-17). | RF-56 |
| `EXTRACTION_NOT_FAILED` | 409 | Reintento sobre un documento que no está en ERROR_EXTRACCION (⏳ PA-17). | RF-16 |
| `DECISION_CONFLICT` | 409 | Decisión simultánea sobre el mismo documento (⏳ PA-14). | RF-58 |
| `INVALID_REQUEST` | 400 | Petición mal formada (cuerpo no interpretable o campos de tipo incorrecto). | RF-68 |

### 5.4 Códigos de problema

Lista cerrada: los códigos exactos del conjunto dorado, sin cambios, más el genérico `MISSING_FIELD` (D12).

| Código | Significado | Requisitos | Caso dorado |
|---|---|---|---|
| `TOTAL_MISMATCH` | El total indicado no es base + IVA indicado. | RF-27, RF-28 | `total-mismatch` |
| `TAX_MISMATCH` | El IVA indicado no es el porcentaje de la base (HALF_UP al céntimo). | RF-26, RF-28 | `tax-mismatch` |
| `MISSING_ISSUER_TAX_ID` | El emisor no tiene NIF. | RF-20 | `missing-tax-id` |
| `MISSING_INVOICE_NUMBER` | No hay número de factura. | RF-21 | `missing-invoice-number` |
| `MISSING_ISSUE_DATE` | No hay fecha de emisión. | RF-22 | `missing-date` |
| `AMBIGUOUS_DATE` | La fecha admite varias interpretaciones; `issueDate` queda a null. | RF-23, RF-24 | `ambiguous-date` |
| `FUTURE_DATE` | La fecha de emisión es posterior a la fecha actual del sistema en el momento de la extracción. | RF-25 | `future-date` |
| `DUPLICATE_OF:<id>` | Mismo NIF de emisor, número y total que el documento `<id>`. | RF-37 | `duplicate-exact` |
| `POSSIBLE_DUPLICATE_OF:<id>` | Mismo NIF de emisor y número que `<id>`, total distinto. | RF-38 | `duplicate-conflict` |
| `ILLEGIBLE` | Campos clave ilegibles; van a null. | RF-32 | `illegible` |
| `NOT_AN_INVOICE` | El documento no es una factura ni una rectificativa. | RF-33 | `receipt` |
| `UNSUPPORTED_CURRENCY` | Divisa distinta de EUR. | RF-34 | `foreign-currency` |
| `MISSING_FIELD` | Falta un campo obligatorio sin código específico; indica el campo afectado. | RF-18 | — |

## 6. Casos del conjunto dorado como entradas de prueba

Los 20 casos de `src/test/resources/golden/` son la fuente de verdad de la extracción y los problemas esperados. `duplicate-exact` y `duplicate-conflict` solo se juzgan con `clean-21` ya recibido; `future-date` se juzga contra una fecha fija (`2026-12-20`), que es solo del conjunto dorado. Los casos llegan al extractor simulado mediante el registro de escenarios, reconocidos por el contenido de un fichero PDF o imagen. El conjunto dorado no incluye fallo total de extracción, extracción parcial ni reintento: esos escenarios no tienen caso dorado; el fallo total y el fallo seguido de reintento con éxito se incluyen en el registro de escenarios.

## 7. Trazabilidad

Cada requisito se verificará con el test descrito. Niveles: **U** = test unitario de la lógica; **API** = test del contrato de la API; **INT** = test de integración con persistencia real. Los nombres definitivos se fijarán al implementar. Los tests *pendientes* no pueden escribirse hasta responder la pregunta indicada.

| Requisito | Nivel | Test que lo verificará | Estado |
|---|---|---|---|
| RF-01 | API | Subir un PDF o una imagen válidos devuelve `201` con el identificador y el documento ya extraído; el historial contiene la recepción en RECIBIDO. | pendiente de PA-02 |
| RF-02 | API | Subir un fichero de tipo no permitido devuelve el error de tipo no admitido, la cola y el listado siguen vacíos, no hay auditoría y el registro de la aplicación anota un error de cliente. | definido |
| RF-03 | API | Subir un fichero un byte mayor que el máximo devuelve error de tamaño y no crea documento; uno de exactamente el máximo se acepta. | pendiente de PA-02 |
| RF-04 | API | Subir sin fichero devuelve el error de fichero ausente y no crea documento. | definido |
| RF-05 | API | PENDIENTE: subir un fichero vacío y uno corrupto produce el comportamiento decidido en PA-03. | pendiente de PA-03 |
| RF-06 | API | Subir dos veces el mismo fichero devuelve `201` y después `200` con el mismo identificador, hay un único documento y el historial no cambia; también si el documento está en estado final. | pendiente de PA-13 |
| RF-07 | API | Subir clean-21 y después otro fichero de contenido distinto con la misma factura crea dos documentos y el segundo queda marcado como duplicado. | definido |
| RF-08 | INT | Tras subir un fichero, el historial contiene la secuencia RECIBIDO → EXTRAYENDO antes de cualquier estado posterior. | definido |
| RF-09 | API | Tras subir un fichero, RECIBIDO y EXTRAYENDO constan en el historial, la respuesta no los da como estado actual y la cola no contiene documentos en ellos. | definido |
| RF-10 | API | El detalle de un documento extraído coincide campo a campo con el expected.json del caso dorado, con null donde el documento no lo dice. | definido |
| RF-11 | API | El detalle de clean-21 devuelve "193.36", "4" y "21" como cadenas, y ningún importe como número. | definido |
| RF-12 | U | Extraer diez veces el mismo contenido produce resultados idénticos. | definido |
| RF-13 | U | Para los escenarios del registro, el extractor devuelve extracción limpia, extracción con cada código de problema y fallo total. | definido |
| RF-14 | INT | Una entrada que provoca fallo total deja el documento en ERROR_EXTRACCION, con la causa en el historial y ausente de la cola. | definido |
| RF-15 | API | Un documento en ERROR_EXTRACCION se recupera por identificador y aparece en el listado filtrado por ese estado. | definido |
| RF-16 | INT | Con el escenario que falla una vez, reintentar registra la transición a EXTRAYENDO y el resultado con éxito. | definido |
| RF-17 | INT | Un reintento que acierta lleva el documento a LISTO_PARA_REVISAR o NECESITA_REVISION y vuelve a comprobar duplicados. | definido |
| RF-18 | INT | Una extracción parcial lleva el documento a NECESITA_REVISION con sus problemas (MISSING_FIELD con el campo si no hay código específico) y nunca a ERROR_EXTRACCION. | definido |
| RF-19 | U | Un documento con IVA mal y sin número de factura devuelve ambos problemas. | definido |
| RF-20 | U | El caso missing-tax-id produce exactamente MISSING_ISSUER_TAX_ID. | definido |
| RF-21 | U | El caso missing-invoice-number produce exactamente MISSING_INVOICE_NUMBER. | definido |
| RF-22 | U | El caso missing-date produce exactamente MISSING_ISSUE_DATE. | definido |
| RF-23 | U | El caso ambiguous-date produce exactamente AMBIGUOUS_DATE con issueDate null. | definido |
| RF-24 | U | 03/04/2026 sin contexto es ambigua; 16/03/2026 y «16 de marzo de 2026» se convierten a 2026-03-16. | definido |
| RF-25 | U | El caso future-date, juzgado contra la fecha de referencia 2026-12-20, produce FUTURE_DATE; una fecha igual o anterior no. Fuera del conjunto dorado se juzga contra la fecha actual del sistema. | definido |
| RF-26 | U | El caso tax-mismatch produce exactamente TAX_MISMATCH; el caso rounding (31,605 → 31,61) no produce problema. | definido |
| RF-27 | U | El caso total-mismatch produce exactamente TOTAL_MISMATCH. | definido |
| RF-28 | U | En tax-mismatch no aparece TOTAL_MISMATCH; en total-mismatch no aparece TAX_MISMATCH. | definido |
| RF-29 | U | El caso credit-note no produce ningún problema. | definido |
| RF-30 | U | El caso clean-discount (500,00 − 50,00 = 450,00; IVA 94,50) no produce ningún problema. | definido |
| RF-31 | U | PENDIENTE: un documento con una línea o una base que no cuadra produce el problema decidido en PA-07. | pendiente de PA-07 (discrepancias de línea y base) |
| RF-32 | U | El caso illegible produce exactamente ILLEGIBLE, con los campos ilegibles a null. | definido |
| RF-33 | U | El caso receipt produce exactamente NOT_AN_INVOICE. | pendiente de PA-08 |
| RF-34 | U | El caso foreign-currency produce exactamente UNSUPPORTED_CURRENCY. | definido |
| RF-35 | INT | El caso clean-21 termina en LISTO_PARA_REVISAR. | definido |
| RF-36 | INT | Cada caso con problema del conjunto dorado termina en NECESITA_REVISION. | definido |
| RF-37 | INT | Tras clean-21, subir duplicate-exact crea un segundo documento en NECESITA_REVISION con DUPLICATE_OF apuntando al primero. | pendiente de PA-21 |
| RF-38 | INT | Tras clean-21, subir duplicate-conflict crea un documento en NECESITA_REVISION con POSSIBLE_DUPLICATE_OF apuntando al primero. | pendiente de PA-21 |
| RF-39 | INT | Subir los casos limpios del conjunto dorado no produce marcas de duplicado; tampoco un documento sin NIF ni uno que solo coincide con un rechazado. | definido |
| RF-40 | INT | Reintentar la extracción de un documento no lo marca como duplicado de sí mismo. | definido |
| RF-41 | API | El detalle de duplicate-exact contiene el identificador de clean-21 y este se puede consultar. | pendiente de PA-21 |
| RF-42 | API | Un duplicado exacto se aprueba con motivo y pasa a APROBADO. | definido |
| RF-43 | API | Con documentos en cada estado, la cola devuelve solo los de esos dos estados. | definido |
| RF-44 | API | La entrada de un documento con problemas contiene todos esos datos con los valores esperados. | definido |
| RF-45 | API | PENDIENTE: con más documentos que el tamaño de página, la cola respeta el orden y la paginación decididos en PA-22. | pendiente de PA-22 |
| RF-46 | API | Tras aprobar o rechazar un documento, ya no aparece en la cola. | definido |
| RF-47 | API | El detalle de un documento aprobado contiene estado, campos, problemas, motivo e historial completo. | pendiente de PA-19 |
| RF-48 | API | Consultar un identificador inexistente devuelve el error de documento no encontrado. | definido |
| RF-49 | API | Aprobar clean-21, con y sin motivo, lo deja en APROBADO y lo registra en el historial. | definido |
| RF-50 | API | Aprobar total-mismatch con motivo lo deja en APROBADO y el historial contiene el motivo y TOTAL_MISMATCH. | definido |
| RF-51 | API | Aprobar un documento en NECESITA_REVISION sin motivo devuelve el error de motivo y el documento sigue en NECESITA_REVISION. | pendiente de PA-16 |
| RF-52 | API | Rechazar un documento de cada estado con motivo lo deja en RECHAZADO con el motivo en el historial. | definido |
| RF-53 | API | Rechazar sin motivo devuelve el error de motivo y el documento conserva su estado. | pendiente de PA-16 |
| RF-54 | API | PENDIENTE: un motivo en blanco se trata como ausente y uno por encima del límite decidido en PA-16 se rechaza. | pendiente de PA-16 |
| RF-55 | API | Aprobar un documento ya rechazado devuelve el error de ya decidido, el documento sigue RECHAZADO con su motivo original y el historial contiene el intento. | definido |
| RF-56 | API | Decidir un documento en ERROR_EXTRACCION devuelve el error de no revisable y el estado no cambia. | pendiente de PA-17 |
| RF-57 | API | Aprobar un identificador inexistente devuelve el error de documento no encontrado. | definido |
| RF-58 | INT | Dos peticiones simultáneas, una de aprobar y otra de rechazar, dejan un único estado final y una única transición de decisión en el historial. | pendiente de PA-14 |
| RF-59 | INT | Cada transición de un recorrido completo deja un registro con origen, destino, instante, evento y actor («revisor» o «sistema»). | definido |
| RF-60 | INT | El registro de la transición de total-mismatch contiene TOTAL_MISMATCH; el de clean-21 contiene una lista vacía. | definido |
| RF-61 | INT | El registro de una aprobación y el de un rechazo contienen el motivo enviado. | definido |
| RF-62 | INT | Tras un intento sobre un documento ya decidido, el historial tiene una entrada de intento y el número de transiciones no cambia. | definido |
| RF-63 | API | El historial se devuelve ordenado y no existe operación que modifique o borre un registro. | pendiente de PA-19 |
| RF-64 | INT | Si falla el registro de auditoría, el cambio de estado no se aplica y el documento conserva el estado anterior. | definido |
| RF-65 | INT | Tras llevar documentos a varios estados y reiniciar el sistema, todos los datos y el historial siguen igual. | definido |
| RF-66 | INT | Subir un fichero, reiniciar y volver a subirlo devuelve el mismo identificador. | definido |
| RF-67 | INT | PENDIENTE: tras reiniciar, reintentar la extracción de un documento en ERROR_EXTRACCION funciona según lo decidido en PA-20. | pendiente de PA-20 |
| RF-68 | API | Cada error del contrato devuelve un código estable y un mensaje no vacío. | definido |

## 8. Preguntas abiertas

Quedan **11 preguntas abiertas** de 25. Las resueltas conservan su número y sus opciones como contexto y llevan la marca **Resuelta**. Cada pregunta abierta indica sus opciones y una recomendación. De PA-07 queda además sin decidir el tratamiento de las discrepancias de línea y base (RF-31).

### PA-01 — Tipos de fichero aceptados

**Resuelta:** D10.

El enunciado exige validar el tipo pero no dice cuáles. Si solo se aceptan PDF e imagen, los documentos del conjunto dorado (texto plano) no se pueden subir tal cual: hace falta una versión PDF o imagen de cada uno (véase PA-05).

- **A.** Solo PDF.
- **B.** PDF e imágenes (PNG, JPEG).
- **C.** PDF, imágenes y texto plano (`text/plain`).

**Recomendación previa:** La opción B: es lo que se espera de una entrada de facturas, y el coste son las versiones PDF/imagen de los casos dorados que el extractor simulado necesita reconocer (PA-05). La opción C evita esos ficheros pero acepta en producción un tipo solo por comodidad de las pruebas. En cualquier caso el tipo debería comprobarse por el contenido real y no solo por el tipo o la extensión declarados, que controla el cliente.

**Bloqueaba:** RF-01, RF-02.

### PA-02 — Tamaño máximo del fichero

No hay límite definido; condiciona los tests de frontera y la capacidad que se exige al sistema.

- **A.** 5 MB.
- **B.** 10 MB.
- **C.** 20 MB.

**Recomendación:** La opción B, con el valor exacto aceptado y un byte más rechazado. Los documentos sintéticos pesan unos pocos KB; un límite alto solo importa para PDF e imágenes reales.

**Bloquea:** RF-01, RF-03.

### PA-03 — Fichero vacío o corrupto de un tipo permitido

Tipo y tamaño pueden ser válidos y el fichero inservible (0 bytes, PDF truncado). La decisión 7 solo cubre «tipo o tamaño».

- **A.** Rechazar el fichero vacío en la subida (como no válido) y dejar que la extracción gestione el corrupto.
- **B.** Aceptar ambos y que la extracción los lleve a ERROR_EXTRACCION.
- **C.** Aceptar ambos y que la extracción los marque como ILLEGIBLE (NECESITA_REVISION).

**Recomendación:** La opción A: el vacío es detectable sin extraer. El corrupto es el caso típico de fallo total (decisión 6) o de ILLEGIBLE, y esa frontera conviene fijarla en PA-05.

**Bloquea:** RF-05.

### PA-04 — Extracción síncrona o asíncrona: qué devuelve la subida y cómo se observa un documento en curso

**Resuelta:** D9.

RECIBIDO y EXTRAYENDO solo son observables si la subida devuelve antes de extraer y hay forma de consultar el progreso. Hay que decidir: (1) qué devuelve la subida, el documento ya en estado de revisión o un documento en curso; (2) qué código HTTP lleva la primera subida frente a la repetición idempotente del mismo fichero; (3) cómo se observa un documento en curso; y (4) qué pasa con un documento que se queda en EXTRAYENDO (reinicio, extractor colgado).

- **A.** Síncrona: la subida devuelve el documento ya tras la extracción (LISTO_PARA_REVISAR, NECESITA_REVISION o ERROR_EXTRACCION). Primera subida `201 Created`; repetición idempotente `200 OK` con el documento existente. RECIBIDO y EXTRAYENDO solo quedan en el historial, no como estado actual observable.
- **B.** Asíncrona: la subida devuelve el documento en curso (RECIBIDO o EXTRAYENDO) con `202 Accepted` y su ubicación; la repetición idempotente devuelve `200 OK` con el documento existente en su estado actual. El cliente observa el avance consultando el detalle (y el listado por estado) hasta que sale de RECIBIDO/EXTRAYENDO.
- **C.** Configurable: síncrona por defecto y asíncrona a petición del cliente.

**Recomendación previa:** La opción B: sin ella los estados RECIBIDO y EXTRAYENDO del modelo serían inobservables, y el extractor real será asíncrono. El coste es esperar en los tests, mitigado porque el simulado termina de inmediato. Habría que decidir también qué hace el sistema con un EXTRAYENDO huérfano tras un reinicio (reanudar o pasar a ERROR_EXTRACCION).

**Bloqueaba:** RF-01, RF-06, RF-08, RF-09.

### PA-05 — Cómo produce el extractor simulado cada escenario de forma determinista

**Resuelta:** D11. No fija qué devuelve un contenido no registrado.

El simulado debe ser determinista y reproducible en tests (RF de determinismo) y poder llegar a LISTO_PARA_REVISAR, a NECESITA_REVISION con cada código de problema y a ERROR_EXTRACCION. Tres obstáculos: el fichero subido no lleva dicha información; si solo se aceptan PDF e imagen, los documentos dorados son texto y habría que generar versiones PDF/imagen; y el conjunto dorado **no tiene ningún caso de fallo total ni de extracción parcial**.

- **A.** Registro de escenarios por contenido: junto a cada caso dorado hay un fichero de prueba (PDF o imagen) y el simulado reconoce su contenido exacto y devuelve el `expected.json` del caso; un contenido no registrado produce fallo total. Se añaden ficheros de prueba para fallo total, extracción parcial y fallo recuperable.
- **B.** Por nombre del fichero (p. ej. `clean-21.pdf`, `fallo-total.pdf`): sencillo, pero el escenario depende de un metadato que controla el cliente y mezcla nombre con contenido (idempotencia, PA-12).
- **C.** En los tests, el extractor simulado se sustituye por un doble configurado caso a caso; el simulado de la aplicación solo cubre un conjunto mínimo de escenarios.

**Recomendación previa:** La opción A: reutiliza el conjunto dorado como verdad y ejercita el recorrido completo, incluida la idempotencia por contenido. Cómo se reconoce «el mismo contenido» es una decisión de diseño posterior (sección 9).

**Bloqueaba:** RF-12, RF-13.

### PA-06 — Reintento de extracción: límite, intentos y determinismo

**Resuelta:** D11: el reintento con éxito se ejercita con el escenario que falla una vez y responde al reintentar. No fija un límite de reintentos.

Contradicción aparente: si el extractor es determinista, reintentar un fallo total repite el fallo y no habría forma de probar un reintento con éxito. Tampoco se dice cuántos reintentos hay ni si cada intento se audita.

- **A.** El resultado depende del contenido y del número de intento (el simulado puede «fallar la primera vez y acertar la segunda» según el fichero de prueba), sin límite de reintentos.
- **B.** El reintento siempre repite el resultado; solo se prueba que se vuelve a intentar.
- **C.** Como la A, con un máximo de reintentos (p. ej. 3) tras el que el documento queda en error definitivo.

**Recomendación previa:** La opción A: sigue siendo determinista (función de contenido e intento) y permite probar el éxito tras reintento. Cada intento se registra en la auditoría. El límite puede esperar a la extracción real.

**Bloqueaba:** RF-12, RF-16.

### PA-07 — Campos obligatorios frente a la lista cerrada de códigos

**Resuelta:** D12, en lo relativo a campos ausentes. Las discrepancias de línea y base siguen sin decidir (RF-31).

Contradicción: la decisión 6 dice que cualquier campo a null es un problema detectado, pero la lista de códigos solo tiene tres de campo ausente (NIF del emisor, número, fecha) más ILLEGIBLE. No hay código para total, divisa, cliente o líneas ausentes, ni para «la base no es la suma de las líneas» o «una línea no cuadra». Tampoco se dice si una divisa null es UNSUPPORTED_CURRENCY.

- **A.** Solo son obligatorios los tres campos con código; los demás nulls se aceptan sin problema y las discrepancias de línea/base se ignoran en este corte.
- **B.** Ampliar la lista de códigos (p. ej. `MISSING_TOTAL`, `LINE_MISMATCH`, `SUBTOTAL_MISMATCH`), lo que cambia el conjunto dorado.
- **C.** Tratar los demás nulls como ILLEGIBLE y las discrepancias de línea/base como TOTAL_MISMATCH.

**Recomendación previa:** La opción A para el corte, anotando como deuda la ampliación de códigos con su caso dorado. La opción B es más correcta pero obliga a cambiar el conjunto dorado fuera de este alcance. Divisa null: sin problema, hasta decidir lo contrario.

**Bloqueaba:** RF-18, RF-31, RF-34.

### PA-08 — Qué tipos de documento disparan NOT_AN_INVOICE

El conjunto dorado solo tiene el ticket (`RECEIPT`). El tipo `UNKNOWN` no está cubierto: ¿es NOT_AN_INVOICE, ILLEGIBLE o ninguno?

- **A.** `RECEIPT` y `UNKNOWN` producen NOT_AN_INVOICE.
- **B.** Solo `RECEIPT`; `UNKNOWN` produce ILLEGIBLE.
- **C.** `RECEIPT` y `UNKNOWN` producen NOT_AN_INVOICE y, si además hay campos ilegibles, se añade ILLEGIBLE.

**Recomendación:** La opción A. Un documento que no se puede clasificar tampoco es una factura procesable, y ILLEGIBLE se reserva para facturas degradadas.

**Bloquea:** RF-33.

### PA-09 — Contra qué fecha se juzga FUTURE_DATE en producción

**Resuelta:** D19.

El conjunto dorado usa una fecha de referencia fija (2026-12-20) para que `future-date` no caduque. En producción «futuro» es relativo a una fecha que hay que fijar, y además influye la zona horaria (una factura fechada «hoy» cerca de medianoche) y los reintentos (validar de nuevo meses después).

- **A.** La fecha actual del sistema en el momento de cada validación.
- **B.** La fecha de recepción del documento: el resultado es estable aunque se reintente la extracción más tarde.
- **C.** Una fecha de referencia configurable, con la fecha actual por defecto.

**Recomendación previa:** La opción B: hace el resultado reproducible entre intentos y permite que los tests fijen la fecha de recepción en 2026-12-20 para usar el conjunto dorado sin cambios. La zona horaria con la que se obtiene el día queda por decidir.

**Bloqueaba:** RF-25.

### PA-10 — Contra qué documentos se comparan los duplicados

**Resuelta:** D15.

No se dice contra qué estados cuenta un documento existente. Los documentos en RECIBIDO, EXTRAYENDO o ERROR_EXTRACCION no tienen campos extraídos, así que no pueden coincidir; quedan APROBADO, RECHAZADO y los de la cola. Tampoco se dice qué enlazar si hay varios coincidentes o si el original es a su vez un duplicado.

- **A.** Contra todos los documentos con campos extraídos, incluido RECHAZADO, y se enlaza al más antiguo.
- **B.** Solo contra documentos en la cola o APROBADO (un RECHAZADO no cuenta).
- **C.** Solo contra documentos APROBADO.

**Recomendación previa:** La opción A: un documento rechazado por un error de captura puede reaparecer corregido y conviene señalarlo; enlazar el más antiguo evita cadenas de duplicados.

**Bloqueaba:** RF-37, RF-38.

### PA-11 — Identidad del emisor y definición de «importe» en duplicados

**Resuelta:** D14.

«Mismo emisor» puede ser el NIF o el nombre, con variantes de escritura; «importe» puede ser el total o la base. Sin NIF del emisor (MISSING_ISSUER_TAX_ID) no hay identidad fiable.

- **A.** NIF normalizado (mayúsculas, sin separadores); si falta, no se evalúa duplicado; importe = total.
- **B.** NIF si existe; si no, nombre normalizado; importe = total.
- **C.** NIF y nombre deben coincidir; importe = total y base.

**Recomendación previa:** La opción A: evita falsos positivos por nombres parecidos y el caso sin NIF ya queda señalado por MISSING_ISSUER_TAX_ID. Se asume que el importe es el total impreso.

**Bloqueaba:** RF-37, RF-38, RF-39.

### PA-12 — Repetición del mismo fichero cuando el documento ya está decidido o en error

**Resuelta:** D16.

La decisión 5 devuelve el documento ya creado, pero no dice qué pasa si ese documento está ya en un estado final (APROBADO, RECHAZADO) o en ERROR_EXTRACCION, ni si se avisa de que ya existía, ni qué código HTTP se usa (véase PA-04).

- **A.** Siempre devuelve el existente, sea cual sea su estado, con una marca de «ya existía»; el reintento solo se hace con la operación de reintento.
- **B.** Si está en ERROR_EXTRACCION, la subida repetida reintenta la extracción; en los demás casos devuelve el existente.
- **C.** Si está RECHAZADO, la subida repetida crea un documento nuevo.

**Recomendación previa:** La opción A, que es la decisión 5 tomada al pie de la letra: un rechazo es definitivo y reenviar tras corregir implica un fichero distinto.

**Bloqueaba:** RF-06.

### PA-13 — Subidas simultáneas del mismo fichero o de la misma factura

Dos subidas simultáneas del mismo fichero podrían crear dos documentos; dos facturas iguales simultáneas podrían no detectarse como duplicado.

- **A.** Garantizar que el mismo contenido da un único documento y que la comparación de duplicados ve siempre los documentos ya creados.
- **B.** Garantizar solo la unicidad por contenido y aceptar una carrera residual en duplicados de negocio.
- **C.** No garantizar nada en este corte.

**Recomendación:** La opción A, porque son invariantes de datos y no de rendimiento. Cómo se garantizan es una decisión de diseño posterior.

**Bloquea:** RF-06.

### PA-14 — Aprobar y rechazar a la vez el mismo documento

La decisión 8 cubre decidir un documento ya decidido, pero no dos decisiones simultáneas sobre uno aún pendiente.

- **A.** Gana la primera petición en llegar; la segunda recibe un error de conflicto y su intento se registra como en la decisión 8.
- **B.** Gana la última (sobrescribe).
- **C.** Se rechazan ambas y el revisor debe repetir.

**Recomendación:** La opción A: es coherente con la decisión 8 (la segunda petición se ve igual que un documento ya decidido). La opción B perdería una decisión registrada; la opción C es confusa. Se aplicaría igual a dos aprobaciones simultáneas.

**Bloquea:** RF-58.

### PA-15 — Motivo al aprobar un documento limpio (LISTO_PARA_REVISAR)

**Resuelta:** D13.

Contradicción: el alcance dice «aprobar o rechazar con motivo obligatorio», pero la decisión 4 solo exige motivo para aprobar desde NECESITA_REVISION. Rechazar exige motivo siempre; lo que no está claro es aprobar desde LISTO_PARA_REVISAR.

- **A.** Lo admite opcional.
- **B.** Lo exige siempre.
- **C.** No lo admite (se rechaza la petición si lo trae).

**Recomendación previa:** La opción A: no hay problemas que justificar y exigirlo añade fricción sin valor de auditoría; si se envía, se registra.

**Bloqueaba:** RF-49.

### PA-16 — Formato y límites del motivo

«Motivo obligatorio» no define si un texto en blanco vale, ni su longitud mínima y máxima, ni si es libre o de catálogo.

- **A.** Texto libre, al menos un carácter no blanco, máximo 1000 caracteres.
- **B.** Texto libre de al menos 10 caracteres.
- **C.** Código de un catálogo más texto opcional.

**Recomendación:** La opción A: es lo mínimo que hace el motivo comprobable. Catálogos y longitud mínima pueden llegar con la experiencia de uso.

**Bloquea:** RF-51, RF-53, RF-54.

### PA-17 — Decidir o reintentar sobre estados no decidibles, y decisiones inválidas

La decisión 8 solo cubre APROBADO y RECHAZADO. Faltan decidir sobre RECIBIDO, EXTRAYENDO o ERROR_EXTRACCION, reintentar un documento que no está en error y una decisión sin motivo donde es obligatorio: ¿se audita el intento?

- **A.** Error de «no revisable» (o «no está en error»), sin registrar el intento.
- **B.** Igual, pero registrando el intento en la auditoría como en la decisión 8.
- **C.** Tratarlos como documento no encontrado.

**Recomendación:** La opción B, por coherencia con la decisión 8.

**Bloquea:** RF-56.

### PA-18 — Qué se registra como actor sin usuarios

**Resuelta:** D17.

La tabla de transiciones pide «quién puede provocarla» y la auditoría registra qué pasó, pero el corte no tiene usuarios, roles ni autenticación. Hay que registrar algo sin construir un sistema de usuarios encubierto.

- **A.** Solo el rol funcional que provoca el evento (REVISOR, SISTEMA, CLIENTE de la API), sin identidad.
- **B.** Además, un identificador libre que envía el cliente, no verificado.
- **C.** Nada: la auditoría registra el evento pero no el actor.

**Recomendación previa:** La opción A: deja constancia de qué clase de actor actuó sin afirmar una identidad que no se puede verificar. El identificador libre puede añadirse cuando haya usuarios.

**Bloqueaba:** RF-59.

### PA-19 — Cómo se consulta la auditoría

Los requisitos de auditoría deben poder comprobarse a través de la API, pero el enunciado no incluye una operación de consulta.

- **A.** Dentro del detalle del documento.
- **B.** Operación propia de consulta de la auditoría de un documento.
- **C.** No se expone.

**Recomendación:** La opción A: contrato mínimo. Si el historial crece, pasar a una operación propia con paginación. La opción C haría la auditoría imposible de verificar desde fuera.

**Bloquea:** RF-47, RF-63.

### PA-20 — Disponibilidad del fichero original tras la subida

Reintentar la extracción necesita el contenido original. El enunciado exige que el documento sobreviva entre subida y revisión, pero no dice si el fichero original debe seguir disponible. Descargarlo está fuera de alcance (exportación). Dónde y cómo se guarda es una decisión de diseño posterior.

- **A.** Debe seguir disponible al menos mientras el documento no esté en un estado final.
- **B.** Debe seguir disponible siempre.
- **C.** No se conserva: el reintento exige volver a subir el fichero.

**Recomendación:** La opción A: hace posible el reintento de la decisión 6 sin obligar a conservar para siempre ficheros de documentos decididos. La opción C hace inútil el reintento.

**Bloquea:** RF-67.

### PA-21 — Representación de los problemas con enlace en la API

El conjunto dorado escribe `DUPLICATE_OF:<id>` como una sola cadena; en la API conviene saber el código y el documento enlazado por separado.

- **A.** Cadena compuesta como en el conjunto dorado.
- **B.** Código (`DUPLICATE_OF`) y campo aparte con el identificador del documento enlazado.
- **C.** Ambos.

**Recomendación:** La opción B, con la conversión a la cadena compuesta documentada para comparar con el conjunto dorado. El contrato de esta especificación usa la forma compuesta provisionalmente.

**Bloquea:** RF-37, RF-38, RF-41.

### PA-22 — Orden, paginación y filtros de la cola

No se define el orden en que el revisor ve los documentos ni qué pasa con colas largas.

- **A.** Más antiguo primero, paginación por página y tamaño, sin más filtros.
- **B.** Más antiguo primero, paginación y filtro por estado (LISTO / NECESITA) y por duplicado.
- **C.** Los que NECESITAN revisión primero y luego los LISTOS.

**Recomendación:** La opción A, que es lo mínimo útil. Los filtros llegan cuando haya volumen real.

**Bloquea:** RF-45.

### PA-23 — Rastro de las subidas rechazadas

**Resuelta:** D20.

Contradicción de fondo: la decisión 7 no crea documento y la auditoría cuelga de un documento, así que una subida rechazada no puede auditarse por documento.

- **A.** Sin rastro: solo la respuesta de error.
- **B.** Registro técnico (no auditoría de documento) con el motivo del rechazo, el nombre y el tamaño.
- **C.** Registro global de auditoría de subidas rechazadas.

**Recomendación previa:** La opción B, como diagnóstico, sin entrar en el modelo de documentos.

**Relacionado:** RF-02, RF-03.

### PA-24 — ¿El reintento de extracción vuelve a comprobar duplicados?

**Resuelta:** D18.

Un reintento puede devolver un resultado distinto (otro emisor, número o importe) y, entre el primer intento y el reintento, pueden haber llegado otros documentos. Además, el documento no debe contarse a sí mismo.

- **A.** Sí: se vuelven a ejecutar validaciones y duplicados contra el estado actual, excluyendo el propio documento, y se sustituyen los problemas anteriores.
- **B.** No: se conservan las marcas de duplicado del primer intento y solo se repiten las demás validaciones.
- **C.** Sí, pero solo si cambian el emisor, el número o el importe.

**Recomendación previa:** La opción A: es la más simple de explicar y deja el resultado como si el documento se hubiera extraído bien a la primera. Los problemas anteriores quedan en la auditoría.

**Bloqueaba:** RF-17.

### PA-25 — Alcance del extractor simulado: los 20 casos dorados o un subconjunto

**Resuelta:** D11.

El simulado puede reproducir los 20 casos del conjunto dorado o solo los necesarios para ejercitar cada estado y cada código. El conjunto dorado no cubre fallo total, extracción parcial ni reintento (PA-05, PA-06, PA-07), que habría que añadir aparte.

- **A.** Los 20 casos más los escenarios extra (fallo total, extracción parcial, fallo recuperable).
- **B.** Un subconjunto mínimo: clean-21, un caso por cada código de problema y los escenarios extra.
- **C.** Los 20 casos, y los escenarios extra solo mediante dobles en los tests.

**Recomendación previa:** La opción A: una vez existen los ficheros de prueba (PA-05), reproducir los 20 es barato y convierte el conjunto dorado en test de extremo a extremo. Los escenarios extra no se añaden al conjunto dorado en este corte, sino al registro del simulado.

**Bloqueaba:** RF-13.
**Relacionado:** RF-13.

## 9. Decisiones de diseño posteriores

Esta especificación no las toma; quedan para la fase de diseño y no condicionan los requisitos:

- Producto y modelo de persistencia de documentos y auditoría.
- Dónde y cómo se almacena el fichero original (condicionado por PA-20).
- Cómo se reconoce que dos ficheros tienen el mismo contenido (condiciona PA-05, PA-12 y PA-13 solo en cómo se garantiza).
- Mecanismo que garantiza las invariantes de concurrencia (PA-13, PA-14).
- Formato de los identificadores de documento.
- Librerías y frameworks.
