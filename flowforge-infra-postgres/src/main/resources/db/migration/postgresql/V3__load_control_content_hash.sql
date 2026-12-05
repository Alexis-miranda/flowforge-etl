-- Duplicate-load detection by content: the same bytes uploaded under another file name
-- must be rejected too. The hash is nullable because rows loaded before this migration,
-- and loads started without a fingerprint, only have their file identifier.
ALTER TABLE public.cashloadcontrol
    ADD COLUMN IF NOT EXISTS contentsha256 CHAR(64);

ALTER TABLE public.cashloadcontrol
    DROP CONSTRAINT IF EXISTS cashloadcontrol_contentsha256_format;
ALTER TABLE public.cashloadcontrol
    ADD CONSTRAINT cashloadcontrol_contentsha256_format
        CHECK (contentsha256 IS NULL OR contentsha256 ~ '^[0-9a-f]{64}$');

-- A unique index (not a constraint) so that NULLs, which are never equal, stay allowed.
CREATE UNIQUE INDEX IF NOT EXISTS ux_cashloadcontrol_contentsha256
    ON public.cashloadcontrol (contentsha256);
