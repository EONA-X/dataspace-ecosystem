-- EDC 0.15.0 -> 0.16.0: participant_context.state codes.
--
-- 0.15 stored the IdentityHub ParticipantContextState as 0 / 1 / 2 (CREATED / ACTIVATED / DEACTIVATED).
-- 0.16 reads the table through the Connector store, whose enum uses 100 / 200 / 300. An unknown code maps
-- to null and the store fails with a NullPointerException on the first lookup, which aborts the boot of
-- the runtime.
--
-- Idempotent: the old and new code ranges do not overlap, so a replay or a 0.16 database is left alone.
-- This set runs in the issuer-service runtime too: no-op when the table does not exist.

DO $$
BEGIN
    IF EXISTS (SELECT 1
               FROM information_schema.columns
               WHERE table_name = 'participant_context'
                 AND column_name = 'state'
                 AND table_schema = current_schema()) THEN
        UPDATE participant_context
        SET state = CASE state WHEN 0 THEN 100 WHEN 1 THEN 200 WHEN 2 THEN 300 END
        WHERE state IN (0, 1, 2);
    END IF;
END
$$;
