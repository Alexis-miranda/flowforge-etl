-- FlowForge ETL PostgreSQL baseline (Flyway V1).
--
-- Consolidates the former hand-applied scripts docs/postgresql/001 to 004 and the
-- API's schema.sql. Every statement is idempotent on purpose: Flyway is configured
-- with baselineVersion=0, so databases created with the old scripts also run this
-- migration once, which creates any missing table and normalizes constraint names
-- (the former 003 upgrade) without touching existing data.

-- ---- from 001-request-outbox.sql ----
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

-- ---- from 003-partial-success-migration.sql ----
-- Upgrade existing PostgreSQL installations for partial cash processing.
ALTER TABLE public.etlexecution
    ADD COLUMN IF NOT EXISTS totalrecords INTEGER NOT NULL DEFAULT 0;
ALTER TABLE public.etlexecution
    ADD COLUMN IF NOT EXISTS validrecords INTEGER NOT NULL DEFAULT 0;
ALTER TABLE public.etlexecution
    ADD COLUMN IF NOT EXISTS rejectedrecords INTEGER NOT NULL DEFAULT 0;

ALTER TABLE public.etlexecution
    DROP CONSTRAINT IF EXISTS etlexecution_status_check;
ALTER TABLE public.etlexecution
    ADD CONSTRAINT etlexecution_status_check
    CHECK (status IN ('RUNNING', 'SUCCEEDED', 'PARTIAL_SUCCESS', 'FAILED'));

ALTER TABLE public.etlexecution
    DROP CONSTRAINT IF EXISTS etlexecution_check;
ALTER TABLE public.etlexecution
    DROP CONSTRAINT IF EXISTS etlexecution_record_counts_check;
ALTER TABLE public.etlexecution
    ADD CONSTRAINT etlexecution_record_counts_check
    CHECK (totalrecords >= 0 AND validrecords >= 0 AND rejectedrecords >= 0
        AND totalrecords = validrecords + rejectedrecords);

ALTER TABLE public.etlexecution
    DROP CONSTRAINT IF EXISTS etlexecution_check1;
ALTER TABLE public.etlexecution
    DROP CONSTRAINT IF EXISTS etlexecution_terminal_timestamp_check;
ALTER TABLE public.etlexecution
    ADD CONSTRAINT etlexecution_terminal_timestamp_check
    CHECK (
        (status = 'RUNNING' AND finishedat IS NULL)
        OR (status IN ('SUCCEEDED', 'PARTIAL_SUCCESS', 'FAILED')
            AND finishedat IS NOT NULL AND finishedat >= startedat)
    );

-- ---- from 002-cash-schema.sql ----
-- FlowForge Cash PostgreSQL schema.
-- Equivalent business tables from docs/cash/sql/01, 03, 04, 05, 06 and 08.
-- Apply after docs/postgresql/001-request-outbox.sql.
-- Identifiers are intentionally unquoted and therefore stored in lowercase.

CREATE TABLE IF NOT EXISTS public.cashstaging (
    id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    accountcode VARCHAR(100),
    adjustmentid VARCHAR(100),
    currency VARCHAR(10),
    amount NUMERIC(19,4),
    sourcefile VARCHAR(260) NOT NULL,
    receivedat TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    processingstatus VARCHAR(20) NOT NULL DEFAULT 'RECEIVED'
);

CREATE TABLE IF NOT EXISTS public.cashrejected (
    id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    accountcode VARCHAR(100),
    adjustmentid VARCHAR(100),
    currency VARCHAR(10),
    amount VARCHAR(50),
    sourcefile VARCHAR(260) NOT NULL,
    rejectionreason VARCHAR(1000) NOT NULL,
    rejectedat TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS public.t_master_cash (
    id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    sourcefile VARCHAR(260) NOT NULL,
    backofficecode VARCHAR(50),
    sourcerownumber BIGINT,
    accountcode VARCHAR(100),
    adjustmentid VARCHAR(100),
    currency VARCHAR(10),
    amount NUMERIC(19,4),
    rawrecord TEXT,
    processingstatus VARCHAR(20) NOT NULL
        CHECK (processingstatus IN ('ACCEPTED', 'REJECTED')),
    rejectionreason VARCHAR(1000),
    createdat TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS ix_t_master_cash_sourcefile
    ON public.t_master_cash (sourcefile, sourcerownumber);

CREATE TABLE IF NOT EXISTS public.cashloadcontrol (
    sourcefile VARCHAR(260) PRIMARY KEY,
    loadedat TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS public.cashoutputdelivery (
    sourcefile VARCHAR(260) PRIMARY KEY,
    backofficecode VARCHAR(50) NOT NULL,
    outputfilename VARCHAR(260) NOT NULL,
    outputdirectory VARCHAR(1000) NOT NULL,
    csvpayload BYTEA NOT NULL,
    payloadsha256 CHAR(64) NOT NULL,
    deliverystatus VARCHAR(20) NOT NULL DEFAULT 'PENDING'
        CHECK (deliverystatus IN ('PENDING', 'PUBLISHED')),
    createdat TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    publishedat TIMESTAMPTZ,
    lasterror VARCHAR(1000),
    publishedpath VARCHAR(2000),
    publishedsha256 CHAR(64),
    publishedexecutionid VARCHAR(100)
);

-- Configurable Back Office sources used by the API upload flow.
CREATE TABLE IF NOT EXISTS public.flowforge_source_registry (
    source_code VARCHAR(30) PRIMARY KEY,
    display_name VARCHAR(120) NOT NULL,
    country_code CHAR(2) NOT NULL,
    functional_area VARCHAR(30) NOT NULL,
    format_code VARCHAR(40) NOT NULL,
    file_extension VARCHAR(10) NOT NULL,
    delimiter CHAR(1) NOT NULL,
    has_header BOOLEAN NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT flowforge_source_registry_code_not_blank CHECK (LENGTH(TRIM(source_code)) > 0),
    CONSTRAINT flowforge_source_registry_name_not_blank CHECK (LENGTH(TRIM(display_name)) > 0),
    CONSTRAINT flowforge_source_registry_country_format CHECK (country_code ~ '^[A-Z]{2}$'),
    CONSTRAINT flowforge_source_registry_area CHECK (functional_area = 'CASH'),
    CONSTRAINT flowforge_source_registry_extension CHECK (file_extension = '.csv')
);

-- The optional reconciliation schema is intentionally not included here.

-- ---- from 004-front-simulator.sql ----
-- Synthetic FRONT receiver acknowledgements.
-- Apply after docs/postgresql/002-cash-schema.sql.
CREATE TABLE IF NOT EXISTS public.frontsimulatorreceipt (
    acknowledgement_id UUID PRIMARY KEY,
    sourcefile VARCHAR(260) NOT NULL,
    backofficecode VARCHAR(50) NOT NULL,
    outputfilename VARCHAR(260) NOT NULL,
    payloadsha256 CHAR(64) NOT NULL,
    receiverstatus VARCHAR(20) NOT NULL CHECK (receiverstatus IN ('ACCEPTED', 'REJECTED')),
    recordcount INTEGER NOT NULL CHECK (recordcount >= 0),
    acceptedcount INTEGER NOT NULL CHECK (acceptedcount >= 0),
    rejectedcount INTEGER NOT NULL CHECK (rejectedcount >= 0),
    rejectionreason VARCHAR(1000),
    receivedat TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_frontsimulatorreceipt_artifact UNIQUE (sourcefile, payloadsha256),
    CONSTRAINT ck_frontsimulatorreceipt_counts CHECK (acceptedcount + rejectedcount = recordcount)
);
CREATE INDEX IF NOT EXISTS ix_frontsimulatorreceipt_receivedat
    ON public.frontsimulatorreceipt (receivedat DESC);

-- ---- application users (formerly flowforge-api schema.sql) ----
CREATE TABLE IF NOT EXISTS flowforge_app_user (
    username VARCHAR(100) PRIMARY KEY,
    password_hash VARCHAR(100) NOT NULL,
    role VARCHAR(20) NOT NULL CHECK (role IN ('ADMIN', 'VIEWER')),
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT flowforge_app_user_username_not_blank CHECK (LENGTH(TRIM(username)) > 0)
);
