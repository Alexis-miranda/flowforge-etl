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
