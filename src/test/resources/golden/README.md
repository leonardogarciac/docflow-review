# Conjunto dorado de DocFlow Review

Veinte documentos sintéticos con su resultado esperado. Sirven de **juez de la extracción**: para cada caso, el extractor recibe `document.txt` y su salida se compara con `expected.json`.

## Reglas

- **Todo dato es sintético.** Empresas inventadas, direcciones ficticias (códigos postales `000xx`, población «Villademo») y NIF/CIF inventados con formato y carácter de control válidos. No hay datos de personas reales. Si algún identificador coincidiera con uno real, sería por azar y debe sustituirse.
- **Ningún caso se cambia sin revisar a mano el esperado.** El `expected.json` es la verdad de referencia; si se modifica un documento o un esperado, se recalcula y revisa a mano cada importe. No se regenera un esperado a partir de la salida del extractor.

## Estructura

```
golden/
├── manifest.json        referenceDate y lista de casos (id, category, description)
├── README.md
└── cases/<id>/
    ├── document.txt     el documento tal como lo vería el extractor (texto plano)
    └── expected.json    extracción y problemas esperados
```

En `manifest.json`, `category` coincide con el `id` (un caso por categoría).

## Esquema de `expected.json`

Idéntico en los 20 casos:

```json
{
  "documentType": "INVOICE | CREDIT_NOTE | RECEIPT | UNKNOWN",
  "issuer": { "name": "...", "taxId": "..." },
  "customer": { "name": "...", "taxId": "..." },
  "invoiceNumber": "...",
  "issueDate": "YYYY-MM-DD",
  "currency": "EUR | USD",
  "lines": [ { "description": "...", "quantity": "...", "unitPrice": "...", "amount": "..." } ],
  "discountAmount": "0.00",
  "subtotal": "...", "taxRate": "21", "taxAmount": "...", "total": "...",
  "expectedIssues": []
}
```

Convenciones:

- **Importes, cantidades y precios son cadenas decimales con punto** (`"1210.00"`, `"2.5"`), nunca números JSON, para no perder precisión.
- `taxRate` es un porcentaje en cadena: `"21"`, `"10"`, `"4"`, `"0"`; nunca `0.21`.
- Un campo ausente en el documento es `null`; nunca se inventa.
- `discountAmount` es un importe positivo (`"0.00"` si no hay descuento) y `subtotal = suma de líneas − discountAmount`. En el documento el descuento aparece impreso con signo menos.
- En un caso exento, `taxRate` es `"0"` y `taxAmount` es `"0.00"` (no `null`).
- En `CREDIT_NOTE`, los importes de línea, `subtotal`, `taxAmount` y `total` son negativos y `taxRate` es positivo. Para que se cumpla `amount = quantity × unitPrice`, la `quantity` de las líneas es negativa (`"-2"`) y `unitPrice` positivo; `discountAmount` es `"0.00"`.
- `expectedIssues` usa solo estos códigos: `TOTAL_MISMATCH`, `TAX_MISMATCH`, `MISSING_ISSUER_TAX_ID`, `MISSING_INVOICE_NUMBER`, `MISSING_ISSUE_DATE`, `AMBIGUOUS_DATE`, `FUTURE_DATE`, `DUPLICATE_OF:<id>`, `POSSIBLE_DUPLICATE_OF:<id>`, `ILLEGIBLE`, `NOT_AN_INVOICE`, `UNSUPPORTED_CURRENCY`.
- En los casos con problema, el campo esperado refleja lo **impreso** en el documento (p. ej. en `total-mismatch`, `total` es el total impreso, no el correcto).

### Regla aritmética

- `amount` de línea = `quantity × unitPrice` redondeado al céntimo (HALF_UP).
- `taxAmount` = HALF_UP(`subtotal × taxRate / 100`, 2).
- `total` = `subtotal + taxAmount`, exacto.

El caso `rounding` ejerce el redondeo HALF_UP tanto en líneas (`2.5 × 3.35 = 8.375 → 8.38`; `7 × 0.145 = 1.015 → 1.02`) como en el IVA (`150.50 × 21 % = 31.605 → 31.61`).

### Formato de los documentos

Los importes de `document.txt` van en formato español (`1.210,00 €`, cantidades `2,5`), salvo `foreign-currency`, en formato anglosajón (`1,778.70 USD`). Las fechas se generaron como `dd/mm/aaaa`, pero eso describe cómo se crearon los documentos sintéticos, **no una regla que el extractor pueda asumir** (véase «Norma sobre fechas»). Los NIF se escriben sin separadores.

## Norma sobre fechas

El extractor **no asume el locale ni el formato español de una fecha**. Una fecha como `03/04/2026`, sin contexto que la desambigüe, puede ser el 3 de abril o el 4 de marzo: debe marcarse `AMBIGUOUS_DATE` y `issueDate` queda a `null`; no se convierte a una fecha ISO adivinada.

- `dd/mm/aaaa` describe cómo se generaron los documentos sintéticos, no una regla de interpretación.
- Solo se convierte a ISO una fecha que el propio documento hace inequívoca: un día mayor que 12 (p. ej. `16/03/2026` solo puede ser día/mes), un mes escrito con letras o un contexto explícito del formato. Por eso en todos los casos salvo `ambiguous-date` el día es mayor que 12.
- `ambiguous-date` (`03/04/2026`) es el caso que juzga esta norma.

## Fecha de referencia

`FUTURE_DATE` se juzga contra `referenceDate` (`2026-12-20`, en `manifest.json`), **no contra la fecha actual**, para que `future-date` (emitida el 15/02/2027) no caduque al llegar 2027. Un juez que aplique la regla debe usar esa fecha como «hoy».

## Casos que necesitan contexto

`duplicate-exact` y `duplicate-conflict` solo pueden juzgarse con **`clean-21` cargado como contexto** (documento ya conocido del mismo emisor y número):

- `duplicate-exact`: mismo emisor, número e importes que `clean-21` → `DUPLICATE_OF:clean-21`.
- `duplicate-conflict`: mismo emisor y número, pero importe distinto → `POSSIBLE_DUPLICATE_OF:clean-21`.

Sin ese contexto, ambos son facturas limpias sin problemas.

## Decisiones en `receipt` e `illegible`

En ambos se extrae lo que se lee de verdad y `null` en lo demás.

**`receipt`** (ticket de caja, `NOT_AN_INVOICE`):

- `documentType`: `RECEIPT`.
- `issuer`: nombre (tal como está impreso, en mayúsculas) y CIF se leen.
- `customer`: `name` y `taxId` a `null`; el ticket no identifica cliente.
- `invoiceNumber`: `null`. El «Ticket: 004512» es un número de ticket, no de factura.
- `issueDate`: `2026-12-14`, impresa en el ticket; `currency`: `EUR`.
- `lines`: las tres líneas del ticket, que suman el total.
- `discountAmount`: `"0.00"`; el ticket no muestra descuento.
- `subtotal`, `taxRate`, `taxAmount`: `null`; solo imprime «TOTAL (IVA incluido)» y no desglosa base ni IVA. `total`: `"10.40"`.

**`illegible`** (texto degradado, `ILLEGIBLE`):

- `documentType`: `INVOICE`; la cabecera «FACTURA» es legible.
- `issuer.name` y `customer.name` son legibles; ambos `taxId` están degradados → `null`.
- `invoiceNumber` e `issueDate`: `null` (degradados; la fecha solo conserva fragmentos).
- `currency`: `EUR` (cabecera «IMPORTE (EUR)» y símbolo `€` legibles).
- `lines`: solo la primera línea, legible. La segunda está degradada y se omite.
- `taxRate`: `"21"`, legible en «IVA 21%».
- `subtotal`, `taxAmount`, `total`: `null` (ilegibles).
- `discountAmount`: `null`; la zona donde aparecería un descuento está degradada, así que no se puede afirmar `"0.00"`.

## Cómo añadir un caso

1. Elegir un `id` en minúsculas con guiones, nuevo y único.
2. Crear `cases/<id>/document.txt` con datos **sintéticos** y, si lleva NIF/CIF, con carácter de control correcto.
3. Escribir `cases/<id>/expected.json` con el esquema completo y las convenciones de arriba. Un caso debe juzgar **una sola cosa**: salvo el defecto de su categoría, todo debe cuadrar.
4. Calcular a mano (o con un script independiente del extractor) la aritmética y revisar el esperado.
5. Añadir la entrada (`id`, `category`, `description`) a `manifest.json`.
6. Si depende de otro caso como contexto (duplicados), documentarlo en este README.
