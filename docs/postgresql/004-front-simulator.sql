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
