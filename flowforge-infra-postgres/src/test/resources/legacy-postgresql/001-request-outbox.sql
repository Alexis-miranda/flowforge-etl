-- FlowForge PostgreSQL baseline.
-- PostgreSQL equivalents of docs/sql/04, 05, 06 and 07.
-- Names are unquoted intentionally; PostgreSQL stores them in lowercase.
-- Apply once to an empty FlowForge database before starting API/workers.

CREATE TABLE IF NOT EXISTS public.etlexecution (
    executionid VARCHAR(36) PRIMARY KEY,
    pipelineid VARCHAR(200) NOT NULL,
    status VARCHAR(20) NOT NULL
        CHECK (status IN ('RUNNING', 'SUCCEEDED', 'PARTIAL_SUCCESS', 'FAILED')),
    failedstepid VARCHAR(200),
    errormessage TEXT,
    startedat TIMESTAMPTZ NOT NULL,
    finishedat TIMESTAMPTZ,
    totalrecords INTEGER NOT NULL DEFAULT 0 CHECK (totalrecords >= 0),
    validrecords INTEGER NOT NULL DEFAULT 0 CHECK (validrecords >= 0),
    rejectedrecords INTEGER NOT NULL DEFAULT 0 CHECK (rejectedrecords >= 0),
    CHECK (totalrecords = validrecords + rejectedrecords),
    CHECK (
        (status = 'RUNNING' AND finishedat IS NULL)
        OR (status IN ('SUCCEEDED', 'PARTIAL_SUCCESS', 'FAILED')
            AND finishedat IS NOT NULL AND finishedat >= startedat)
    )
);

CREATE INDEX IF NOT EXISTS ix_etlexecution_pipelineid_startedat
    ON public.etlexecution (pipelineid, startedat DESC);

CREATE TABLE IF NOT EXISTS public.etlstepexecution (
    executionid VARCHAR(36) NOT NULL
        REFERENCES public.etlexecution(executionid),
    stepid VARCHAR(200) NOT NULL,
    stepname VARCHAR(500) NOT NULL,
    status VARCHAR(20) NOT NULL
        CHECK (status IN ('RUNNING', 'SUCCEEDED', 'FAILED', 'SKIPPED')),
    startedat TIMESTAMPTZ,
    finishedat TIMESTAMPTZ,
    exceptiontype VARCHAR(1000),
    errormessage TEXT,
    causetype VARCHAR(1000),
    causemessage TEXT,
    skipreason VARCHAR(1000),
    failureclassification VARCHAR(50),
    PRIMARY KEY (executionid, stepid)
);

CREATE INDEX IF NOT EXISTS ix_etlstepexecution_execution_status
    ON public.etlstepexecution (executionid, status);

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
    publishedat TIMESTAMPTZ,
    publishattempts INTEGER NOT NULL DEFAULT 0 CHECK (publishattempts >= 0),
    lasterror TEXT,
    CHECK (
        (status = 'PENDING' AND publishedat IS NULL)
        OR (status = 'PUBLISHED' AND publishedat IS NOT NULL)
    )
);

CREATE INDEX IF NOT EXISTS ix_etloutboxmessage_status_createdat
    ON public.etloutboxmessage (status, createdat, messageid);

-- Deliberately independent of etlexecution: workers acquire a lease before
-- inserting the RUNNING audit row. Released rows are retained so fencing
-- tokens can only increase and never reset.
CREATE TABLE IF NOT EXISTS public.etlexecutionlease (
    executionid VARCHAR(36) PRIMARY KEY,
    ownerid VARCHAR(200),
    leaseuntil TIMESTAMPTZ NOT NULL,
    fencingtoken BIGINT NOT NULL CHECK (fencingtoken >= 1)
);
