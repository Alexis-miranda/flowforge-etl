-- FlowForge PostgreSQL baseline: durable execution requests and transactional outbox.
-- Identifiers are intentionally unquoted so PostgreSQL stores them in lowercase.

CREATE TABLE IF NOT EXISTS public.etlpipelineexecutionrequest (
    executionid VARCHAR(36) PRIMARY KEY,
    pipelinetype VARCHAR(200) NOT NULL,
    requestedat TIMESTAMPTZ NOT NULL,
    payload BYTEA NOT NULL
);

CREATE TABLE IF NOT EXISTS public.etloutboxmessage (
    messageid VARCHAR(36) PRIMARY KEY,
    executionid VARCHAR(36) NOT NULL UNIQUE
        REFERENCES public.etlpipelineexecutionrequest(executionid),
    status VARCHAR(20) NOT NULL CHECK (status IN ('PENDING', 'PUBLISHED')),
    createdat TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    publishedat TIMESTAMPTZ NULL,
    publishattempts INTEGER NOT NULL DEFAULT 0 CHECK (publishattempts >= 0),
    lasterror TEXT NULL,
    CHECK (
        (status = 'PENDING' AND publishedat IS NULL)
        OR (status = 'PUBLISHED' AND publishedat IS NOT NULL)
    )
);

CREATE INDEX IF NOT EXISTS ix_etloutboxmessage_status_createdat
    ON public.etloutboxmessage(status, createdat, messageid);
