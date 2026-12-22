-- Modelo de datos del diseño (sección 3), limitado a lo que escribe la subida. Las columnas de la
-- clave de duplicado, de la decisión y del motivo llegan con sus incrementos.

CREATE TABLE document (
    id               uuid        PRIMARY KEY,
    arrival_seq      bigint      GENERATED ALWAYS AS IDENTITY,
    received_at      timestamptz NOT NULL,
    status           text        NOT NULL CHECK (status IN ('RECIBIDO', 'EXTRAYENDO', 'LISTO_PARA_REVISAR',
                                     'NECESITA_REVISION', 'ERROR_EXTRACCION', 'APROBADO', 'RECHAZADO')),
    version          integer     NOT NULL,
    content_hash     bytea       NOT NULL UNIQUE,
    file_name        text        NOT NULL,
    content_type     text        NOT NULL,
    size_bytes       bigint      NOT NULL,
    attempts_started integer     NOT NULL,
    attempts_failed  integer     NOT NULL,
    extraction       jsonb
);

CREATE INDEX document_status_arrival ON document (status, received_at, arrival_seq);

CREATE TABLE document_file (
    document_id uuid  PRIMARY KEY REFERENCES document (id) ON DELETE CASCADE,
    content     bytea NOT NULL
);

CREATE TABLE document_issue (
    document_id         uuid    NOT NULL REFERENCES document (id) ON DELETE CASCADE,
    position            integer NOT NULL,
    code                text    NOT NULL,
    field               text,
    related_document_id uuid,
    PRIMARY KEY (document_id, position)
);

-- Solo de inserción: la aplicación no modifica ni borra entradas.
CREATE TABLE audit_entry (
    seq         bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    document_id uuid        NOT NULL REFERENCES document (id) ON DELETE CASCADE,
    type        text        NOT NULL CHECK (type IN ('TRANSITION', 'ATTEMPT')),
    at          timestamptz NOT NULL,
    actor       text        NOT NULL CHECK (actor IN ('CLIENTE', 'REVISOR', 'SISTEMA')),
    event       text        NOT NULL,
    from_status text,
    to_status   text,
    data        jsonb       NOT NULL
);

CREATE INDEX audit_entry_document ON audit_entry (document_id, at, seq);
