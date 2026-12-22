-- Clave de duplicado (DD-10), rellenada desde la extracción de los documentos ya guardados. No marca
-- entre sí los que ya lo estaban: la especificación no tiene una transición que cambie su estado.

ALTER TABLE document
    ADD COLUMN issuer_tax_id_norm text,
    ADD COLUMN invoice_number     text,
    ADD COLUMN total              numeric;

-- El NIF se normaliza como en Duplicates.normalizeTaxId: solo letras y dígitos, en mayúsculas.
UPDATE document SET
    issuer_tax_id_norm = NULLIF(upper(regexp_replace(extraction -> 'issuer' ->> 'taxId', '[^[:alnum:]]', '', 'g')), ''),
    invoice_number     = extraction ->> 'invoiceNumber',
    total              = CAST(extraction ->> 'total' AS numeric)
WHERE extraction IS NOT NULL;

CREATE INDEX document_duplicate_key ON document (issuer_tax_id_norm, invoice_number);
