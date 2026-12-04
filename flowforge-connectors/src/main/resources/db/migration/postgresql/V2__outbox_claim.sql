-- Lets several dispatchers share the outbox without publishing the same message twice in
-- the same pass: a dispatcher claims a batch with FOR UPDATE SKIP LOCKED and stamps it with
-- its id and a claim expiry. A claim that expires (dispatcher crashed) becomes claimable again.
ALTER TABLE public.etloutboxmessage
    ADD COLUMN IF NOT EXISTS claimedby VARCHAR(100);
ALTER TABLE public.etloutboxmessage
    ADD COLUMN IF NOT EXISTS claimeduntil TIMESTAMPTZ;
