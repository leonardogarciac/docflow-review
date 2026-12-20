# Especificación del primer corte vertical

> **Estado:** borrador para revisión. **Fecha:** 2026-12-20. Solo documentación: esta especificación no implica código.

## 1. Propósito y alcance

Primer corte vertical de DocFlow Review: un documento entra por la API, se extrae con un **extractor simulado determinista** tras una interfaz, aparece en la **cola de revisión** y un revisor lo **aprueba o rechaza con motivo**.

**Dentro:** subida de un fichero con validación de tipo y tamaño; extracción simulada; validación de campos obligatorios, cuadre de importes y duplicados; cola de revisión con detalle; aprobar o rechazar con motivo obligatorio; auditoría de transiciones; persistencia en base de datos.

**Fuera:** organizaciones, usuarios, roles, autenticación, extracción real, exportación, archivado, borrado, corrección manual de campos e interfaz web.

### Referencias y convenciones

- La semántica de los problemas y los importes sigue el conjunto dorado (`src/test/resources/golden/`, su `README.md` y su `manifest.json`): importes como cadenas decimales, `taxRate` en porcentaje, campo ausente a `null`, y la fecha de referencia para `FUTURE_DATE`.
- Los requisitos usan las plantillas EARS: *Ubicuo* («El sistema deberá…»), *Evento* («Cuando…»), *Estado* («Mientras…») y *No deseado* («Si…, entonces…»).
- **⏳ Pendiente de PA-nn** marca un requisito cuyo comportamiento depende de una pregunta abierta (sección 8). Mientras no se responda, ese requisito no está cerrado y su test de la sección 7 queda como pendiente. Ninguna pregunta abierta se ha resuelto en el cuerpo de esta especificación.
- `ERROR_EXTRACCION` es un **nombre propuesto** para el estado de error de extracción, que el enunciado no nombra.

## 2. Decisiones ya tomadas

No se reabren. Cada una se refleja en los requisitos indicados.

| Id | Decisión | Requisitos |
|---|---|---|
| D1 | Duplicado exacto (mismo emisor, número e importe): se crea el documento y va a revisión marcado como duplicado. | RF-33, RF-37 |
| D2 | Posible duplicado (mismo emisor y número, importe distinto): va a revisión marcado, con enlace al documento en conflicto. | RF-34, RF-36 |
| D3 | Cualquier problema detectado manda el documento a NECESITA_REVISION; LISTO_PARA_REVISAR es solo para extracción limpia. | RF-31, RF-32 |
| D4 | Un documento en NECESITA_REVISION puede aprobarse, con motivo obligatorio registrado en auditoría junto a sus problemas. | RF-45, RF-46 |
| D5 | Subida idempotente por contenido: el mismo fichero exacto devuelve el documento ya creado; la misma factura en un fichero distinto es duplicado de negocio. | RF-06, RF-07 |
| D6 | Fallo total de extracción: estado de error visible, fuera de la cola, con reintento. La extracción parcial con campos a null es un problema detectado y va a NECESITA_REVISION. | RF-12, RF-13, RF-14, RF-15 |
| D7 | Fichero no válido por tipo o tamaño: se rechaza la petición sin crear documento. | RF-02, RF-03 |
| D8 | Decidir un documento en estado final: error, sin cambiar nada, con el intento registrado en auditoría. | RF-50, RF-57 |

## 3. Requisitos

### 3.1 Subida de ficheros

- **RF-01** *(Evento)* Cuando un cliente envía un fichero de un tipo permitido y de tamaño no superior al máximo, el sistema deberá crear un documento, registrar su recepción con estado RECIBIDO y devolver su identificador. ⏳ *Pendiente de PA-01, PA-02, PA-04.*
- **RF-02** *(No deseado)* Si el tipo del fichero enviado no está entre los permitidos, entonces el sistema deberá rechazar la petición indicando que el tipo no se admite y no deberá crear ningún documento. ⏳ *Pendiente de PA-01.*
- **RF-03** *(No deseado)* Si el tamaño del fichero enviado supera el máximo, entonces el sistema deberá rechazar la petición indicando que el fichero es demasiado grande y no deberá crear ningún documento. ⏳ *Pendiente de PA-02.*
- **RF-04** *(No deseado)* Si la petición de subida no incluye ningún fichero, entonces el sistema deberá rechazarla indicando que falta el fichero y no deberá crear ningún documento.
- **RF-05** *(No deseado)* Si el fichero enviado está vacío o su contenido está corrupto, entonces el sistema deberá comportarse según se decida en la pregunta abierta indicada. ⏳ *Pendiente de PA-03.*
- **RF-06** *(Evento)* Cuando un cliente envía un fichero cuyo contenido es idéntico, byte a byte, al de un documento ya creado, el sistema deberá devolver ese documento existente sin crear otro y sin modificar su estado ni su historial. ⏳ *Pendiente de PA-12, PA-13.*
- **RF-07** *(Evento)* Cuando un cliente envía un fichero cuyo contenido difiere del de todos los documentos existentes aunque corresponda a la misma factura, el sistema deberá crear un documento nuevo, sujeto a la detección de duplicados de negocio.
### 3.2 Extracción

- **RF-08** *(Evento)* Cuando un documento se ha registrado en RECIBIDO, el sistema deberá iniciar su extracción y registrar el paso a EXTRAYENDO. ⏳ *Pendiente de PA-04.*
- **RF-09** *(Evento)* Cuando la extracción de un documento se completa, el sistema deberá registrar los campos extraídos (tipo de documento, emisor, cliente, número de factura, fecha de emisión, divisa, líneas, descuento, base imponible, tipo de IVA, IVA y total), con los campos ausentes a null y sin inventar ningún valor.
- **RF-10** *(Ubicuo)* El extractor simulado deberá devolver siempre el mismo resultado ante el mismo contenido de fichero (y el mismo número de intento). ⏳ *Pendiente de PA-05, PA-06.*
- **RF-11** *(Ubicuo)* El extractor simulado deberá poder producir, mediante entradas conocidas, un resultado que lleve un documento a cada uno de los estados LISTO_PARA_REVISAR, NECESITA_REVISION y ERROR_EXTRACCION. ⏳ *Pendiente de PA-05.*
- **RF-12** *(No deseado)* Si la extracción de un documento falla por completo, entonces el sistema deberá conservar el documento, registrar su paso a ERROR_EXTRACCION con la causa del fallo y no incluirlo en la cola de revisión.
- **RF-13** *(Estado)* Mientras un documento esté en ERROR_EXTRACCION, el sistema deberá mostrarlo al consultarlo por identificador y al listar documentos por ese estado.
- **RF-14** *(Evento)* Cuando se solicita el reintento de la extracción de un documento en ERROR_EXTRACCION, el sistema deberá registrar el paso a EXTRAYENDO y repetir la extracción. ⏳ *Pendiente de PA-06.*
- **RF-15** *(No deseado)* Si la extracción devuelve algunos campos a null sin fallo total, entonces el sistema deberá tratar la ausencia como problema detectado y enviar el documento a NECESITA_REVISION, sin pasar por ERROR_EXTRACCION. ⏳ *Pendiente de PA-07.*
### 3.3 Validaciones

- **RF-16** *(Evento)* Cuando la extracción de un documento se completa, el sistema deberá ejecutar todas las validaciones y registrar todos los problemas detectados, no solo el primero.
- **RF-17** *(No deseado)* Si el emisor extraído no tiene NIF, entonces el sistema deberá registrar el problema MISSING_ISSUER_TAX_ID.
- **RF-18** *(No deseado)* Si el documento extraído no tiene número de factura, entonces el sistema deberá registrar el problema MISSING_INVOICE_NUMBER.
- **RF-19** *(No deseado)* Si el documento extraído no tiene fecha de emisión, entonces el sistema deberá registrar el problema MISSING_ISSUE_DATE.
- **RF-20** *(No deseado)* Si el documento contiene una fecha de emisión que admite más de una interpretación, entonces el sistema deberá registrar el problema AMBIGUOUS_DATE, dejar la fecha de emisión a null y no registrar además MISSING_ISSUE_DATE.
- **RF-21** *(Ubicuo)* El sistema no deberá asumir el locale ni el formato de una fecha: solo deberá convertir a una fecha ISO una fecha que el propio documento haga inequívoca.
- **RF-22** *(No deseado)* Si la fecha de emisión es posterior a la fecha de referencia, entonces el sistema deberá registrar el problema FUTURE_DATE. ⏳ *Pendiente de PA-09.*
- **RF-23** *(No deseado)* Si el IVA indicado no es igual a la base imponible multiplicada por el tipo y dividida entre 100, redondeado al céntimo con los medios céntimos hacia arriba, entonces el sistema deberá registrar el problema TAX_MISMATCH.
- **RF-24** *(No deseado)* Si el total indicado no es igual a la base imponible más el IVA indicado, entonces el sistema deberá registrar el problema TOTAL_MISMATCH.
- **RF-25** *(Ubicuo)* El sistema no deberá registrar TOTAL_MISMATCH cuando el total indicado es la base imponible más el IVA indicado, aunque el IVA indicado sea incorrecto.
- **RF-26** *(Ubicuo)* El sistema deberá aplicar las mismas reglas de cuadre a los importes negativos de una factura rectificativa, con el tipo de IVA positivo.
- **RF-27** *(No deseado)* Si la base imponible no es la suma de los importes de línea menos el descuento, o el importe de una línea no es cantidad por precio unitario redondeado al céntimo, entonces el sistema deberá comportarse según se decida en la pregunta abierta indicada. ⏳ *Pendiente de PA-07.*
- **RF-28** *(No deseado)* Si campos clave del documento no pueden leerse, entonces el sistema deberá registrar el problema ILLEGIBLE, dejar a null los campos ilegibles y no registrar además problemas de campo ausente por ellos.
- **RF-29** *(No deseado)* Si el documento no es una factura ni una rectificativa, entonces el sistema deberá registrar el problema NOT_AN_INVOICE y no registrar además problemas por los datos propios de una factura que el documento no tiene. ⏳ *Pendiente de PA-08.*
- **RF-30** *(No deseado)* Si la divisa del documento no es EUR, entonces el sistema deberá registrar el problema UNSUPPORTED_CURRENCY. ⏳ *Pendiente de PA-07.*
- **RF-31** *(Evento)* Cuando la validación de un documento termina sin ningún problema, el sistema deberá registrar el paso a LISTO_PARA_REVISAR.
- **RF-32** *(Evento)* Cuando la validación de un documento detecta al menos un problema, el sistema deberá registrar el paso a NECESITA_REVISION y no a LISTO_PARA_REVISAR.
### 3.4 Detección de duplicados

- **RF-33** *(No deseado)* Si un documento tiene el mismo emisor, el mismo número de factura y el mismo importe que un documento existente, entonces el sistema deberá crearlo igualmente, registrar el problema DUPLICATE_OF con el identificador del documento existente y enviarlo a NECESITA_REVISION. ⏳ *Pendiente de PA-10, PA-11, PA-21.*
- **RF-34** *(No deseado)* Si un documento tiene el mismo emisor y el mismo número de factura que un documento existente pero un importe distinto, entonces el sistema deberá crearlo, registrar el problema POSSIBLE_DUPLICATE_OF con el identificador del documento en conflicto y enviarlo a NECESITA_REVISION. ⏳ *Pendiente de PA-10, PA-11, PA-21.*
- **RF-35** *(Ubicuo)* El sistema no deberá marcar como duplicado un documento cuyo emisor o cuyo número de factura difieren de los de todos los documentos existentes. ⏳ *Pendiente de PA-11.*
- **RF-36** *(Ubicuo)* El detalle de un documento marcado como duplicado o posible duplicado deberá permitir llegar al documento enlazado mediante su identificador. ⏳ *Pendiente de PA-21.*
- **RF-37** *(Ubicuo)* Un documento marcado como duplicado deberá poder aprobarse o rechazarse con las mismas reglas que cualquier otro documento en revisión.
### 3.5 Cola de revisión y detalle

- **RF-38** *(Ubicuo)* La cola de revisión deberá contener exactamente los documentos en LISTO_PARA_REVISAR y NECESITA_REVISION.
- **RF-39** *(Ubicuo)* Cada entrada de la cola deberá mostrar el identificador, el estado, el nombre del fichero original, el emisor, el número de factura, el total, los problemas detectados y el instante de recepción.
- **RF-40** *(Ubicuo)* La cola deberá devolverse con el orden, la paginación y los filtros que se decidan en la pregunta abierta indicada. ⏳ *Pendiente de PA-22.*
- **RF-41** *(Evento)* Cuando un documento sale de LISTO_PARA_REVISAR o NECESITA_REVISION por una decisión, el sistema deberá dejar de mostrarlo en la cola.
- **RF-42** *(Evento)* Cuando se consulta el detalle de un documento, el sistema deberá mostrar su estado, los campos extraídos, los problemas detectados con sus enlaces y su historial de transiciones. ⏳ *Pendiente de PA-19.*
- **RF-43** *(No deseado)* Si se consulta un documento cuyo identificador no existe, entonces el sistema deberá responder con un error de documento no encontrado.
### 3.6 Decisión del revisor

- **RF-44** *(Evento)* Cuando un revisor aprueba un documento en LISTO_PARA_REVISAR, el sistema deberá registrar el paso a APROBADO. ⏳ *Pendiente de PA-15.*
- **RF-45** *(Evento)* Cuando un revisor aprueba un documento en NECESITA_REVISION indicando un motivo, el sistema deberá registrar el paso a APROBADO con el motivo y los problemas que tenía el documento.
- **RF-46** *(No deseado)* Si un revisor intenta aprobar un documento en NECESITA_REVISION sin indicar un motivo, entonces el sistema deberá rechazar la petición con un error de motivo obligatorio y no deberá modificar el documento. ⏳ *Pendiente de PA-16.*
- **RF-47** *(Evento)* Cuando un revisor rechaza un documento en LISTO_PARA_REVISAR o NECESITA_REVISION indicando un motivo, el sistema deberá registrar el paso a RECHAZADO con el motivo.
- **RF-48** *(No deseado)* Si un revisor intenta rechazar un documento sin indicar un motivo, entonces el sistema deberá rechazar la petición con un error de motivo obligatorio y no deberá modificar el documento. ⏳ *Pendiente de PA-16.*
- **RF-49** *(Ubicuo)* El sistema deberá tratar como ausente un motivo formado solo por espacios en blanco y aplicar los límites de longitud que se decidan en la pregunta abierta indicada. ⏳ *Pendiente de PA-16.*
- **RF-50** *(No deseado)* Si un revisor intenta aprobar o rechazar un documento en APROBADO o RECHAZADO, entonces el sistema deberá responder con un error de documento ya decidido, no deberá modificar el documento ni su decisión anterior y deberá registrar el intento en la auditoría.
- **RF-51** *(No deseado)* Si se intenta aprobar o rechazar un documento en RECIBIDO, EXTRAYENDO o ERROR_EXTRACCION, entonces el sistema deberá responder con un error de documento no revisable y no deberá modificar el documento. ⏳ *Pendiente de PA-17.*
- **RF-52** *(No deseado)* Si se intenta decidir sobre un documento cuyo identificador no existe, entonces el sistema deberá responder con un error de documento no encontrado.
- **RF-53** *(No deseado)* Si dos decisiones sobre el mismo documento llegan a la vez, entonces el sistema deberá comportarse según se decida en la pregunta abierta indicada y, en cualquier caso, el documento deberá terminar en un único estado final con una única transición de decisión registrada. ⏳ *Pendiente de PA-14.*
### 3.7 Auditoría

- **RF-54** *(Evento)* Cuando un documento cambia de estado, el sistema deberá registrar el documento, el estado de origen, el estado de destino, el instante, el evento que lo causó y quién lo provocó. ⏳ *Pendiente de PA-18.*
- **RF-55** *(Evento)* Cuando un documento pasa a LISTO_PARA_REVISAR o a NECESITA_REVISION, el sistema deberá registrar en la auditoría el resultado de las validaciones, con la lista de códigos de problema (vacía si no hay).
- **RF-56** *(Evento)* Cuando un revisor aprueba o rechaza un documento, el sistema deberá registrar en la auditoría el motivo indicado.
- **RF-57** *(Evento)* Cuando se intenta decidir un documento ya decidido, el sistema deberá registrar el intento en la auditoría con la decisión intentada, el motivo recibido, el instante y el estado actual, sin tratarlo como una transición.
- **RF-58** *(Ubicuo)* Los registros de auditoría deberán mostrarse en orden cronológico y no deberán poder modificarse ni eliminarse mediante la API. ⏳ *Pendiente de PA-19.*
- **RF-59** *(Ubicuo)* El sistema no deberá cambiar el estado de un documento sin registrar su transición, ni registrar una transición sin cambiar el estado.
### 3.8 Persistencia y errores

- **RF-60** *(Ubicuo)* Los documentos, sus campos extraídos, sus problemas, sus estados, sus decisiones y su auditoría deberán conservarse tras reiniciar el sistema.
- **RF-61** *(Evento)* Cuando tras un reinicio del sistema se envía un fichero idéntico a uno ya recibido, el sistema deberá devolver el documento existente sin crear otro.
- **RF-62** *(Ubicuo)* El sistema deberá permitir el reintento de extracción de un documento en ERROR_EXTRACCION, incluso tras un reinicio, con el tratamiento del fichero original que se decida en la pregunta abierta indicada. ⏳ *Pendiente de PA-20.*
- **RF-63** *(Ubicuo)* Toda respuesta de error deberá incluir un código de error estable y un mensaje en español.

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

Estados finales: `APROBADO` y `RECHAZADO`. `ERROR_EXTRACCION` no es final porque admite reintento. Como no hay usuarios ni roles, «quién» es un tipo de actor funcional (cliente de la API, revisor, sistema); su identificación en la auditoría está pendiente de PA-18.

### 4.1 Transiciones

| Id | Origen | Evento | Destino | Quién | Se registra en auditoría | Requisitos |
|---|---|---|---|---|---|---|
| T-01 | — (no existe) | Recepción de un fichero válido cuyo contenido no existe | RECIBIDO | Cliente | Documento, nombre, tipo y tamaño del fichero, huella de contenido, instante | RF-01 |
| T-02 | RECIBIDO | Inicio de la extracción (⏳ PA-04: cuándo) | EXTRAYENDO | Sistema | Número de intento (1) | RF-08 |
| T-03 | EXTRAYENDO | Extracción completa sin problemas | LISTO_PARA_REVISAR | Sistema | Resultado de validación: lista de problemas vacía | RF-31, RF-55 |
| T-04 | EXTRAYENDO | Extracción completa con al menos un problema | NECESITA_REVISION | Sistema | Resultado de validación: códigos de problema y enlaces a documentos relacionados | RF-32, RF-55 |
| T-05 | EXTRAYENDO | Fallo total de la extracción | ERROR_EXTRACCION | Sistema | Causa del fallo y número de intento | RF-12 |
| T-06 | ERROR_EXTRACCION | Solicitud de reintento | EXTRAYENDO | Cliente o revisor (⏳ PA-18) | Número de intento | RF-14 |
| T-07 | LISTO_PARA_REVISAR | Aprobación | APROBADO | Revisor | Motivo (⏳ PA-15: opcional u obligatorio) | RF-44, RF-56 |
| T-08 | LISTO_PARA_REVISAR | Rechazo con motivo | RECHAZADO | Revisor | Motivo (obligatorio) | RF-47, RF-56 |
| T-09 | NECESITA_REVISION | Aprobación con motivo | APROBADO | Revisor | Motivo (obligatorio) y problemas que tenía el documento | RF-45, RF-56 |
| T-10 | NECESITA_REVISION | Rechazo con motivo | RECHAZADO | Revisor | Motivo (obligatorio) y problemas que tenía el documento | RF-47, RF-56 |

En todas las transiciones se registran además el documento, el estado de origen y de destino, el instante y el evento (RF-54).

### 4.2 Eventos que no producen transición

| Id | Estado | Evento | Resultado | Auditoría | Requisitos |
|---|---|---|---|---|---|
| E-01 | APROBADO, RECHAZADO | Aprobar o rechazar | Error de documento ya decidido; nada cambia | Se registra el intento (decisión intentada, motivo, instante, estado actual) | RF-50, RF-57 |
| E-02 | LISTO_PARA_REVISAR, NECESITA_REVISION | Aprobar o rechazar sin motivo donde es obligatorio | Error de motivo obligatorio; nada cambia | ⏳ PA-17 | RF-46, RF-48 |
| E-03 | RECIBIDO, EXTRAYENDO, ERROR_EXTRACCION | Aprobar o rechazar | Error de documento no revisable; nada cambia | ⏳ PA-17 | RF-51 |
| E-04 | Cualquiera salvo ERROR_EXTRACCION | Solicitar reintento de extracción | Error; nada cambia | ⏳ PA-17 | RF-14 |
| E-05 | Cualquiera | Subir un fichero de contenido idéntico a uno existente | Se devuelve el documento existente | Sin registro: no hay transición | RF-06 |
| E-06 | — (no existe) | Subir un fichero no válido | Error; no se crea documento | ⏳ PA-23 | RF-02, RF-03, RF-04, RF-05 |

## 5. Contrato de API propuesto

Propuesta de contrato; los puntos que dependen de una pregunta abierta están marcados. Los importes, cantidades y tipos son cadenas decimales con punto y `taxRate` es un porcentaje (`"21"`), igual que en el conjunto dorado. Los instantes van en ISO 8601 UTC.

### 5.1 Operaciones

| Id | Operación | Entrada | Salida correcta | Requisitos |
|---|---|---|---|---|
| O-1 | `POST /documents` — subir un documento | Petición `multipart/form-data` con la parte `file`. | `201` con el documento creado, o `200` con el documento existente si el contenido ya se recibió (marca `alreadyExisted: true`). El estado devuelto depende de ⏳ PA-04 y PA-12. | RF-01 a RF-07 |
| O-2 | `GET /documents/{id}` — detalle | Identificador del documento. | `200` con el documento completo (sección 5.2). | RF-42, RF-43 |
| O-3 | `GET /documents?status=` — listar documentos por estado | Estado opcional; paginación ⏳ PA-22. | `200` con la lista de documentos en resumen; con `status=ERROR_EXTRACCION` muestra los fallidos. | RF-13 |
| O-4 | `GET /review-queue` — cola de revisión | Paginación y orden ⏳ PA-22. | `200` con los documentos en LISTO_PARA_REVISAR y NECESITA_REVISION, en resumen. | RF-38 a RF-41 |
| O-5 | `POST /documents/{id}/approval` — aprobar | `{"reason": "…"}`; obligatorio si el documento está en NECESITA_REVISION; ⏳ PA-15 para LISTO_PARA_REVISAR; formato ⏳ PA-16. | `200` con el documento en APROBADO. | RF-44 a RF-46 |
| O-6 | `POST /documents/{id}/rejection` — rechazar | `{"reason": "…"}` obligatorio. | `200` con el documento en RECHAZADO. | RF-47 a RF-49 |
| O-7 | `POST /documents/{id}/extraction-retries` — reintentar la extracción | Identificador del documento (sin cuerpo). | `200` con el documento tras el reintento (⏳ PA-04: si es síncrono; si no, `202`). | RF-14 |

### 5.2 Representación de un documento

```json
{
  "id": "<identificador opaco>",
  "status": "NECESITA_REVISION",
  "file": { "name": "total-mismatch.txt", "contentType": "text/plain", "sizeBytes": 1234 },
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
- `history` incluye transiciones y, con `type: "ATTEMPT"`, los intentos fallidos de decisión (RF-57); su ubicación en el detalle depende de ⏳ PA-19; el campo `actor` de ⏳ PA-18.

### 5.3 Errores

Toda respuesta de error tiene la forma `{"code": "…", "message": "…en español…"}` (RF-63).

| Código | Estado HTTP | Cuándo | Requisitos |
|---|---|---|---|
| `FILE_MISSING` | 400 | La subida no incluye fichero. | RF-04 |
| `FILE_TYPE_NOT_ALLOWED` | 415 | Tipo de fichero no permitido (⏳ PA-01). | RF-02 |
| `FILE_TOO_LARGE` | 413 | Tamaño superior al máximo (⏳ PA-02). | RF-03 |
| `FILE_INVALID` | 400 | Fichero vacío o corrupto (⏳ PA-03: si se rechaza en la subida). | RF-05 |
| `DOCUMENT_NOT_FOUND` | 404 | El identificador no existe. | RF-43, RF-52 |
| `REASON_REQUIRED` | 400 | Falta el motivo donde es obligatorio, o es inválido (⏳ PA-16). | RF-46, RF-48, RF-49 |
| `DOCUMENT_ALREADY_DECIDED` | 409 | Decisión sobre un documento APROBADO o RECHAZADO. | RF-50 |
| `DOCUMENT_NOT_REVIEWABLE` | 409 | Decisión sobre un documento en RECIBIDO, EXTRAYENDO o ERROR_EXTRACCION (⏳ PA-17). | RF-51 |
| `EXTRACTION_NOT_FAILED` | 409 | Reintento sobre un documento que no está en ERROR_EXTRACCION (⏳ PA-17). | RF-14 |
| `DECISION_CONFLICT` | 409 | Decisión concurrente sobre el mismo documento (⏳ PA-14). | RF-53 |
| `INVALID_REQUEST` | 400 | Petición mal formada (cuerpo no interpretable o campos de tipo incorrecto). | RF-63 |

### 5.4 Códigos de problema

Lista cerrada del conjunto dorado; no se añaden otros códigos en este corte (⏳ PA-07 pregunta si hace falta ampliarla).

| Código | Significado | Requisitos | Caso dorado |
|---|---|---|---|
| `TOTAL_MISMATCH` | El total indicado no es base + IVA indicado. | RF-24, RF-25 | `total-mismatch` |
| `TAX_MISMATCH` | El IVA indicado no es el porcentaje de la base (HALF_UP al céntimo). | RF-23, RF-25 | `tax-mismatch` |
| `MISSING_ISSUER_TAX_ID` | El emisor no tiene NIF. | RF-17 | `missing-tax-id` |
| `MISSING_INVOICE_NUMBER` | No hay número de factura. | RF-18 | `missing-invoice-number` |
| `MISSING_ISSUE_DATE` | No hay fecha de emisión. | RF-19 | `missing-date` |
| `AMBIGUOUS_DATE` | La fecha admite varias interpretaciones; `issueDate` queda a null. | RF-20, RF-21 | `ambiguous-date` |
| `FUTURE_DATE` | La fecha de emisión es posterior a la fecha de referencia. | RF-22 | `future-date` |
| `DUPLICATE_OF:<id>` | Mismo emisor, número e importe que el documento `<id>`. | RF-33 | `duplicate-exact` |
| `POSSIBLE_DUPLICATE_OF:<id>` | Mismo emisor y número que `<id>`, importe distinto. | RF-34 | `duplicate-conflict` |
| `ILLEGIBLE` | Campos clave ilegibles; van a null. | RF-28 | `illegible` |
| `NOT_AN_INVOICE` | El documento no es una factura ni una rectificativa. | RF-29 | `receipt` |
| `UNSUPPORTED_CURRENCY` | Divisa distinta de EUR. | RF-30 | `foreign-currency` |

## 6. Casos del conjunto dorado como entradas de prueba

Los 20 casos de `src/test/resources/golden/` son la fuente de verdad de la extracción y los problemas esperados. `duplicate-exact` y `duplicate-conflict` solo se juzgan con `clean-21` ya recibido; `future-date` se juzga contra la fecha de referencia `2026-12-20` (⏳ PA-09). Cómo llega cada caso al extractor simulado depende de ⏳ PA-05.

## 7. Trazabilidad

Cada requisito se verificará con el test descrito. Niveles: **U** = test unitario de la lógica; **API** = test de la capa web con el contrato; **INT** = test de integración con base de datos. Los nombres definitivos se fijarán al implementar. Los tests marcados *pendiente* no pueden escribirse hasta responder la pregunta indicada.

| Requisito | Nivel | Test que lo verificará | Estado |
|---|---|---|---|
| RF-01 | API | Subir un fichero válido devuelve un identificador y el historial del documento contiene la recepción en RECIBIDO. | pendiente de PA-01, PA-02, PA-04 |
| RF-02 | API | Subir un fichero de tipo no permitido devuelve el error de tipo no admitido y la cola y el listado de documentos siguen vacíos. | pendiente de PA-01 |
| RF-03 | API | Subir un fichero de un byte más que el máximo devuelve error de tamaño y no se crea documento; uno de exactamente el máximo se acepta. | pendiente de PA-02 |
| RF-04 | API | Subir sin fichero devuelve el error de fichero ausente y no se crea documento. | definido |
| RF-05 | API | PENDIENTE: subir un fichero vacío y uno corrupto produce el comportamiento decidido en PA-03. | pendiente de PA-03 |
| RF-06 | API | Subir dos veces el mismo fichero devuelve el mismo identificador, hay un único documento y el historial no cambia en la segunda subida. | pendiente de PA-12, PA-13 |
| RF-07 | API | Subir clean-21 y después una versión con distinto formato de la misma factura crea dos documentos y el segundo queda marcado como duplicado. | definido |
| RF-08 | INT | Tras subir un fichero, el historial contiene la secuencia RECIBIDO → EXTRAYENDO antes de cualquier estado posterior. | pendiente de PA-04 |
| RF-09 | API | El detalle de un documento extraído coincide campo a campo con el expected.json del caso del conjunto dorado, con nulls donde el documento no lo dice. | definido |
| RF-10 | U | Extraer diez veces el mismo contenido produce resultados idénticos. | pendiente de PA-05, PA-06 |
| RF-11 | U | Para tres entradas conocidas, el extractor devuelve respectivamente extracción limpia, extracción con problemas y fallo total. | pendiente de PA-05 |
| RF-12 | INT | Un fichero que provoca fallo total deja el documento en ERROR_EXTRACCION, con la causa en el historial y ausente de la cola. | definido |
| RF-13 | API | Un documento en ERROR_EXTRACCION se recupera por identificador y aparece en el listado filtrado por ese estado. | definido |
| RF-14 | INT | Reintentar un documento en ERROR_EXTRACCION registra la transición a EXTRAYENDO y su resultado posterior. | pendiente de PA-06 |
| RF-15 | INT | Una extracción parcial lleva el documento a NECESITA_REVISION con sus problemas y nunca a ERROR_EXTRACCION. | pendiente de PA-07 |
| RF-16 | U | Un documento con IVA mal y sin número de factura devuelve ambos problemas. | definido |
| RF-17 | U | El caso missing-tax-id produce exactamente MISSING_ISSUER_TAX_ID. | definido |
| RF-18 | U | El caso missing-invoice-number produce exactamente MISSING_INVOICE_NUMBER. | definido |
| RF-19 | U | El caso missing-date produce exactamente MISSING_ISSUE_DATE. | definido |
| RF-20 | U | El caso ambiguous-date produce exactamente AMBIGUOUS_DATE con issueDate null. | definido |
| RF-21 | U | 03/04/2026 sin contexto es ambigua; 16/03/2026 y «16 de marzo de 2026» se convierten a 2026-03-16. | definido |
| RF-22 | U | El caso future-date, juzgado contra la fecha de referencia 2026-12-20, produce FUTURE_DATE; una fecha igual o anterior no. | pendiente de PA-09 |
| RF-23 | U | El caso tax-mismatch produce exactamente TAX_MISMATCH; el caso rounding (31,605 → 31,61) no produce problema. | definido |
| RF-24 | U | El caso total-mismatch produce exactamente TOTAL_MISMATCH. | definido |
| RF-25 | U | En tax-mismatch no aparece TOTAL_MISMATCH; en total-mismatch no aparece TAX_MISMATCH. | definido |
| RF-26 | U | El caso credit-note no produce ningún problema. | definido |
| RF-27 | U | PENDIENTE: un documento con una línea o una base que no cuadra produce el problema decidido en PA-07. | pendiente de PA-07 |
| RF-28 | U | El caso illegible produce exactamente ILLEGIBLE, con los campos ilegibles a null. | definido |
| RF-29 | U | El caso receipt produce exactamente NOT_AN_INVOICE. | pendiente de PA-08 |
| RF-30 | U | El caso foreign-currency produce exactamente UNSUPPORTED_CURRENCY. | pendiente de PA-07 |
| RF-31 | INT | El caso clean-21 termina en LISTO_PARA_REVISAR. | definido |
| RF-32 | INT | Cada caso con problema del conjunto dorado termina en NECESITA_REVISION. | definido |
| RF-33 | INT | Tras clean-21, subir duplicate-exact crea un segundo documento en NECESITA_REVISION con DUPLICATE_OF apuntando al primero. | pendiente de PA-10, PA-11, PA-21 |
| RF-34 | INT | Tras clean-21, subir duplicate-conflict crea un documento en NECESITA_REVISION con POSSIBLE_DUPLICATE_OF apuntando al primero. | pendiente de PA-10, PA-11, PA-21 |
| RF-35 | INT | Subir los casos limpios del conjunto dorado, todos con emisor y número distintos, no produce ninguna marca de duplicado. | pendiente de PA-11 |
| RF-36 | API | El detalle de duplicate-exact contiene el identificador de clean-21 y este se puede consultar. | pendiente de PA-21 |
| RF-37 | API | Un duplicado exacto se aprueba con motivo y pasa a APROBADO. | definido |
| RF-38 | API | Con documentos en cada estado, la cola devuelve solo los de esos dos estados. | definido |
| RF-39 | API | La entrada de un documento con problemas contiene todos esos datos con los valores esperados. | definido |
| RF-40 | API | PENDIENTE: con más documentos que el tamaño de página, la cola respeta el orden y la paginación decididos en PA-22. | pendiente de PA-22 |
| RF-41 | API | Tras aprobar o rechazar un documento, ya no aparece en la cola. | definido |
| RF-42 | API | El detalle de un documento aprobado contiene estado, campos, problemas, motivo e historial completo. | pendiente de PA-19 |
| RF-43 | API | Consultar un identificador inexistente devuelve el error de documento no encontrado. | definido |
| RF-44 | API | Aprobar clean-21 lo deja en APROBADO y lo registra en el historial. | pendiente de PA-15 |
| RF-45 | API | Aprobar total-mismatch con motivo lo deja en APROBADO y el historial contiene el motivo y TOTAL_MISMATCH. | definido |
| RF-46 | API | Aprobar un documento en NECESITA_REVISION sin motivo devuelve el error de motivo y el documento sigue en NECESITA_REVISION. | pendiente de PA-16 |
| RF-47 | API | Rechazar un documento de cada estado con motivo lo deja en RECHAZADO con el motivo en el historial. | definido |
| RF-48 | API | Rechazar sin motivo devuelve el error de motivo y el documento conserva su estado. | pendiente de PA-16 |
| RF-49 | API | PENDIENTE: un motivo en blanco se trata como ausente y uno por encima del límite decidido en PA-16 se rechaza. | pendiente de PA-16 |
| RF-50 | API | Aprobar un documento ya rechazado devuelve el error de ya decidido, el documento sigue RECHAZADO con su motivo original y el historial contiene el intento. | definido |
| RF-51 | API | Decidir un documento en ERROR_EXTRACCION devuelve el error de no revisable y el estado no cambia. | pendiente de PA-17 |
| RF-52 | API | Aprobar un identificador inexistente devuelve el error de documento no encontrado. | definido |
| RF-53 | INT | Dos peticiones concurrentes, una de aprobar y otra de rechazar, dejan un único estado final y una única transición de decisión en el historial. | pendiente de PA-14 |
| RF-54 | INT | Cada transición de un recorrido completo deja un registro con origen, destino, instante, evento y actor. | pendiente de PA-18 |
| RF-55 | INT | El registro de la transición de total-mismatch contiene TOTAL_MISMATCH; el de clean-21 contiene una lista vacía. | definido |
| RF-56 | INT | El registro de una aprobación y el de un rechazo contienen el motivo enviado. | definido |
| RF-57 | INT | Tras un intento sobre un documento ya decidido, el historial tiene una entrada de intento y el número de transiciones no cambia. | definido |
| RF-58 | API | El historial se devuelve ordenado y no existe operación que modifique o borre un registro. | pendiente de PA-19 |
| RF-59 | INT | Si falla el registro de auditoría, el cambio de estado no se aplica y el documento conserva el estado anterior. | definido |
| RF-60 | INT | Tras llevar documentos a varios estados y reiniciar el sistema, todos los datos y el historial siguen igual. | definido |
| RF-61 | INT | Subir un fichero, reiniciar y volver a subirlo devuelve el mismo identificador. | definido |
| RF-62 | INT | PENDIENTE: tras reiniciar, reintentar la extracción de un documento en ERROR_EXTRACCION funciona según lo decidido en PA-20. | pendiente de PA-20 |
| RF-63 | API | Cada error del contrato devuelve un código estable y un mensaje no vacío. | definido |

## 8. Preguntas abiertas

Hay **23 preguntas abiertas**. Las tres de mayor impacto, porque bloquean más diseño y más requisitos, son **PA-04**, **PA-07** y **PA-11** (marcadas con ★). Cada una indica sus opciones y una recomendación; ninguna está resuelta en el cuerpo de la especificación.

### PA-01 — Tipos de fichero aceptados

El enunciado exige validar el tipo pero no dice cuáles. Además, los documentos del conjunto dorado son texto plano, no PDF.

- **A.** Solo PDF.
- **B.** PDF e imágenes (PNG, JPEG).
- **C.** PDF y texto plano (`text/plain`).

**Recomendación:** La opción C: permite ejercitar el corte con los documentos del conjunto dorado sin ficheros binarios. El tipo debería comprobarse por el contenido real y no solo por el tipo o la extensión declarados, que el cliente controla.

**Bloquea:** RF-01, RF-02.

### PA-02 — Tamaño máximo del fichero

No hay límite definido; el valor condiciona los tests de frontera y la capacidad de almacenamiento.

- **A.** 5 MB.
- **B.** 10 MB.
- **C.** 20 MB.

**Recomendación:** 10 MB, con el valor exacto del máximo aceptado y un byte más rechazado. Los documentos sintéticos pesan unos pocos KB; el límite alto solo importa para PDF reales.

**Bloquea:** RF-01, RF-03.

### PA-03 — Fichero vacío o corrupto de un tipo permitido

Tipo y tamaño pueden ser válidos y el fichero inservible (0 bytes, PDF truncado). La decisión 7 solo cubre «tipo o tamaño».

- **A.** Rechazar el fichero vacío en la subida (como no válido) y dejar que la extracción gestione el corrupto.
- **B.** Aceptar ambos y que la extracción los lleve a ERROR_EXTRACCION.
- **C.** Aceptar ambos y que la extracción los marque como ILLEGIBLE (NECESITA_REVISION).

**Recomendación:** La opción A: el vacío es detectable sin extraer. Un corrupto es el caso típico de fallo total (decisión 6) o de ILLEGIBLE, y esa frontera conviene fijarla en PA-05.

**Bloquea:** RF-05.

### PA-04 — Extracción síncrona o asíncrona ★

El modelo tiene RECIBIDO y EXTRAYENDO como estados, pero no se dice si el cliente los llega a ver. Cambia el contrato de la subida (qué estado devuelve), los tests (esperar o no) y qué pasa con un documento que se queda en EXTRAYENDO (reinicio, extractor colgado).

- **A.** Síncrona: la subida devuelve el documento ya en su estado tras la extracción; RECIBIDO y EXTRAYENDO existen solo en el historial.
- **B.** Asíncrona: la subida devuelve RECIBIDO o EXTRAYENDO y el cliente consulta después.
- **C.** Configurable, con síncrona por defecto.

**Recomendación:** La opción A para este corte: el extractor simulado es instantáneo y determinista, y evita esperas en los tests. El contrato debería dejar abierta la asincronía para el extractor real. Aun así habría que definir qué ocurre con un EXTRAYENDO huérfano tras un reinicio.

**Bloquea:** RF-01, RF-08.

### PA-05 — Cómo se conduce el extractor simulado para ejercitar cada estado

Debe ser determinista (RF) y permitir llegar a LISTO_PARA_REVISAR, NECESITA_REVISION y ERROR_EXTRACCION. El conjunto dorado cubre los dos primeros, pero **no tiene ningún caso de fallo total**, y el fichero subido no lleva información de qué estado queremos provocar.

- **A.** Por contenido: el simulado reconoce los documentos del conjunto dorado (por su contenido) y devuelve su `expected.json`; para fallo total se reserva un contenido o marcador concreto.
- **B.** Por nombre de fichero (p. ej. `clean-21.txt`, `fail.txt`).
- **C.** Por un marcador dentro del contenido (primera línea `MOCK-CASE: <id>`), sin tocar los documentos del conjunto.

**Recomendación:** La opción A, con un marcador reservado solo para el fallo total y el fallo recuperable (PA-06). Reutiliza el conjunto dorado como verdad y no depende de metadatos del cliente. Hay que decidir también qué devuelve el simulado ante un contenido desconocido (fallo total o resultado genérico).

**Bloquea:** RF-10, RF-11.

### PA-06 — Reintento de extracción: límite, intentos y determinismo

Contradicción aparente: si el extractor es determinista, reintentar un fallo total repite el fallo, y no habría forma de probar un reintento con éxito. Tampoco se dice cuántos reintentos hay ni si cada intento se audita.

- **A.** El resultado depende del contenido y del número de intento (el simulado puede «fallar la primera vez y acertar la segunda» por marcador), sin límite de reintentos.
- **B.** El reintento siempre repite el resultado; solo se prueba que se vuelve a intentar.
- **C.** Como la A, con un máximo de reintentos (p. ej. 3) tras el que el documento queda en error definitivo.

**Recomendación:** La opción A: sigue siendo determinista (función de contenido e intento) y permite probar el éxito tras reintento. Cada intento se registra en la auditoría. El límite puede esperar a la extracción real.

**Bloquea:** RF-10, RF-14.

### PA-07 — Campos obligatorios frente a la lista cerrada de códigos ★

Contradicción: la decisión 6 dice que cualquier campo a null es un problema detectado, pero la lista de códigos solo tiene tres de campo ausente (NIF del emisor, número, fecha) más ILLEGIBLE. No hay código para total, divisa, cliente o líneas ausentes, ni para «la base no es la suma de las líneas» o «una línea no cuadra». Tampoco se dice si divisa null es UNSUPPORTED_CURRENCY.

- **A.** Solo son obligatorios los tres campos con código; los demás nulls se aceptan sin problema y las discrepancias de línea/base se ignoran en este corte.
- **B.** Ampliar la lista de códigos (p. ej. `MISSING_TOTAL`, `LINE_MISMATCH`, `SUBTOTAL_MISMATCH`), lo que cambia el conjunto dorado.
- **C.** Tratar los demás nulls como ILLEGIBLE y las discrepancias de línea/base como TOTAL_MISMATCH.

**Recomendación:** La opción A para el corte, anotando como deuda la ampliación de códigos con su caso dorado correspondiente. La opción B es más correcta pero obliga a cambiar el conjunto dorado fuera de este alcance. Divisa null: sin problema, hasta decidir lo contrario.

**Bloquea:** RF-15, RF-27, RF-30.

### PA-08 — Qué tipos de documento disparan NOT_AN_INVOICE

El conjunto dorado solo tiene el ticket (`RECEIPT`). El tipo `UNKNOWN` no está cubierto: ¿es NOT_AN_INVOICE, ILLEGIBLE o ninguno?

- **A.** `RECEIPT` y `UNKNOWN` producen NOT_AN_INVOICE.
- **B.** Solo `RECEIPT`; `UNKNOWN` produce ILLEGIBLE.
- **C.** `RECEIPT` y `UNKNOWN` producen NOT_AN_INVOICE, y si además hay campos ilegibles se añade ILLEGIBLE.

**Recomendación:** La opción A. Un documento que no se puede clasificar tampoco es una factura procesable, y ILLEGIBLE se reserva para facturas degradadas.

**Bloquea:** RF-29.

### PA-09 — Fuente de la fecha de referencia para FUTURE_DATE

El conjunto dorado usa una fecha fija (2026-12-20) para que `future-date` no caduque, pero en funcionamiento real «futuro» es relativo a hoy.

- **A.** Reloj del sistema siempre; los tests fijan el reloj.
- **B.** Fecha de referencia configurable, con el reloj del sistema por defecto.
- **C.** Fecha fija en el código hasta tener la extracción real.

**Recomendación:** La opción B: permite fijar `2026-12-20` en los tests con el conjunto dorado y usar el reloj real en producción, sin tocar el comportamiento.

**Bloquea:** RF-22.

### PA-10 — Con qué documentos se comparan los duplicados

No se dice contra qué documentos se busca duplicado ni qué enlazar si hay varios o si el original es a su vez un duplicado.

- **A.** Contra todos los documentos con campos extraídos (cualquier estado, incluidos RECHAZADO) y se enlaza al más antiguo.
- **B.** Solo contra documentos en cola o APROBADO (un RECHAZADO no cuenta).
- **C.** Contra todos y se enlazan todos los coincidentes.

**Recomendación:** La opción A: un documento rechazado por error de captura puede reaparecer corregido y conviene señalarlo; enlazar el más antiguo evita cadenas de duplicados.

**Bloquea:** RF-33, RF-34.

### PA-11 — Identidad del emisor y definición de «importe» en duplicados ★

«Mismo emisor» puede ser el NIF o el nombre, con variantes de escritura; «importe» puede ser el total o la base. Además, sin NIF del emisor (MISSING_ISSUER_TAX_ID) no hay identidad fiable.

- **A.** NIF normalizado (mayúsculas, sin separadores); si falta, no se evalúa duplicado; importe = total.
- **B.** NIF si existe; si no, nombre normalizado; importe = total.
- **C.** NIF y nombre deben coincidir; importe = total y base.

**Recomendación:** La opción A: evita falsos positivos por nombres parecidos y el caso sin NIF ya queda señalado por MISSING_ISSUER_TAX_ID. Se asume que el importe es el total impreso.

**Bloquea:** RF-33, RF-34, RF-35.

### PA-12 — Alcance de la subida idempotente por contenido

La decisión 5 devuelve el documento existente, pero no dice qué pasa si ese documento ya está RECHAZADO o en ERROR_EXTRACCION, ni qué código devolver, ni si se avisa de que ya existía.

- **A.** Siempre devuelve el existente, sea cual sea su estado; el reintento es solo por la operación de reintento. Código 200 con una marca de «ya existía».
- **B.** Si está en ERROR_EXTRACCION, la subida reintenta la extracción.
- **C.** Si está RECHAZADO, la subida crea un documento nuevo.

**Recomendación:** La opción A, que es la decisión 5 tomada al pie de la letra: un rechazo es definitivo y reenviar tras corregir implica un fichero distinto.

**Bloquea:** RF-06.

### PA-13 — Subidas concurrentes del mismo fichero o de la misma factura

Dos subidas simultáneas del mismo fichero podrían crear dos documentos; dos facturas iguales simultáneas podrían no detectarse como duplicado.

- **A.** Garantizar que el mismo contenido da un único documento y que la comparación de duplicados ve siempre los documentos ya creados (serializar por contenido y por emisor+número).
- **B.** Garantizar solo la unicidad por contenido y aceptar una carrera residual en duplicados de negocio.
- **C.** No garantizar nada en este corte.

**Recomendación:** La opción A, porque son invariantes de datos y no de rendimiento.

**Bloquea:** RF-06.

### PA-14 — Aprobar y rechazar a la vez el mismo documento

La decisión 8 cubre decidir un documento ya decidido, pero no dos decisiones simultáneas sobre uno aún pendiente.

- **A.** Gana la primera petición en llegar; la segunda recibe un error de conflicto y su intento se registra como en la decisión 8.
- **B.** Gana la última (sobrescribe).
- **C.** Se rechazan ambas y el revisor debe repetir.

**Recomendación:** La opción A: es coherente con la decisión 8 (la segunda petición se ve igual que un documento ya decidido). La opción B perdería una decisión registrada; la opción C es confusa. Se aplicaría igual a dos aprobaciones simultáneas.

**Bloquea:** RF-53.

### PA-15 — Motivo al aprobar un documento en LISTO_PARA_REVISAR

La decisión 4 exige motivo para aprobar NECESITA_REVISION y el enunciado exige motivo para rechazar, pero no dice nada de aprobar un documento limpio.

- **A.** Opcional.
- **B.** Obligatorio siempre.
- **C.** No se admite.

**Recomendación:** La opción A: no hay problemas que justificar y exigirlo añade fricción sin valor de auditoría.

**Bloquea:** RF-44.

### PA-16 — Formato y límites del motivo

«Motivo obligatorio» no define si un texto en blanco vale, ni su longitud mínima y máxima, ni si es libre o de catálogo.

- **A.** Texto libre, al menos un carácter no blanco, máximo 1000 caracteres.
- **B.** Texto libre de al menos 10 caracteres.
- **C.** Código de un catálogo más texto opcional.

**Recomendación:** La opción A: es lo mínimo que hace el motivo comprobable. Catálogos y longitud mínima pueden llegar con la experiencia de uso.

**Bloquea:** RF-46, RF-48, RF-49.

### PA-17 — Decidir o reintentar sobre estados no decidibles

La decisión 8 solo cubre APROBADO y RECHAZADO. Faltan decidir sobre RECIBIDO, EXTRAYENDO o ERROR_EXTRACCION, reintentar un documento que no está en error y una decisión sin motivo donde es obligatorio: ¿se audita el intento?

- **A.** Error de «no revisable» (o «no está en error»), sin registrar el intento.
- **B.** Igual, pero registrando el intento en la auditoría como en la decisión 8.
- **C.** Tratarlos como documento no encontrado.

**Recomendación:** La opción B, por coherencia con la decisión 8.

**Bloquea:** RF-51.

### PA-18 — Quién provoca una transición si no hay usuarios

La tabla de transiciones pide «quién puede provocarla» y la auditoría registra al actor, pero usuarios, roles y autenticación están fuera de alcance.

- **A.** Solo se registra el tipo de actor (CLIENTE, REVISOR, SISTEMA), sin identidad.
- **B.** Además, un nombre de revisor libre en la petición, sin verificar.
- **C.** Un actor fijo y anónimo en todos los casos.

**Recomendación:** La opción A: no inventa una identidad que no se puede verificar. El nombre libre puede añadirse cuando haya usuarios.

**Bloquea:** RF-54.

### PA-19 — Cómo se consulta la auditoría

Los requisitos de auditoría deben poder comprobarse sin leer la base de datos, pero el enunciado no incluye una operación de consulta.

- **A.** Dentro del detalle del documento.
- **B.** Operación propia de consulta de la auditoría de un documento.
- **C.** No se expone; solo se comprueba en base de datos.

**Recomendación:** La opción A: contrato mínimo. Si el historial crece, pasar a una operación propia con paginación.

**Bloquea:** RF-42, RF-58.

### PA-20 — Conservación del fichero original

Reintentar la extracción necesita el contenido original, pero el enunciado solo menciona persistencia de datos. Descargarlo está fuera de alcance (exportación).

- **A.** Se conserva el contenido en la base de datos.
- **B.** Se conserva solo la huella y los metadatos; el reintento exige volver a subir el fichero.
- **C.** Se conserva en un almacenamiento externo con referencia en la base de datos.

**Recomendación:** La opción A con el límite de PA-02: mantiene el corte autocontenido. La opción B hace inútil el reintento de la decisión 6.

**Bloquea:** RF-62.

### PA-21 — Representación de los problemas con enlace en la API

El conjunto dorado escribe `DUPLICATE_OF:<id>` como una sola cadena; en la API conviene saber el código y el documento enlazado por separado.

- **A.** Cadena compuesta como en el conjunto dorado.
- **B.** Código (`DUPLICATE_OF`) y campo aparte con el identificador del documento enlazado.
- **C.** Ambos.

**Recomendación:** La opción B, con la conversión a la cadena compuesta documentada para comparar con el conjunto dorado. El contrato de esta especificación usa la forma compuesta provisionalmente.

**Bloquea:** RF-33, RF-34, RF-36.

### PA-22 — Orden, paginación y filtros de la cola

No se define el orden en que el revisor ve los documentos ni qué pasa con colas largas.

- **A.** Más antiguo primero, paginación por página y tamaño, sin más filtros.
- **B.** Más antiguo primero, paginación y filtro por estado (LISTO / NECESITA) y por duplicado.
- **C.** Los que NECESITAN revisión primero y luego los LISTOS.

**Recomendación:** La opción A, que es lo mínimo útil. Los filtros llegan cuando haya volumen real.

**Bloquea:** RF-40.

### PA-23 — Rastro de las subidas rechazadas

Contradicción de fondo: la decisión 7 no crea documento y la auditoría cuelga de un documento, así que una subida rechazada no puede auditarse por documento.

- **A.** Sin rastro: solo la respuesta de error.
- **B.** Registro técnico (no auditoría de documento) con motivo del rechazo, nombre y tamaño.
- **C.** Registro global de auditoría de subidas rechazadas.

**Recomendación:** La opción B, como diagnóstico, sin entrar en el modelo de documentos.

**Relacionado (no bloquea):** RF-02, RF-03.
