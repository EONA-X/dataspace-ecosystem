-- EDC 0.16.0 -> 0.17.0: flag the DID documents V20261116.4 could not rewrite.
--
-- V20261116.4 recomputes the base64url form of the participant context id from the participant_context_id
-- column. A row without that column keeps its encoded endpoints, so its counterparties still get 404 on the
-- presentation query and 401 on DSP. Nothing is changed here: the id cannot be derived from the document, so
-- those rows must be fixed by hand. This only puts them in the Flyway log.
--
-- Read-only and idempotent. No-op when the table does not exist (issuer-service runtime).

DO $$
DECLARE
    unresolved text;
BEGIN
    IF to_regclass('did_resources') IS NOT NULL THEN
        SELECT string_agg(did, ', ' ORDER BY did) INTO unresolved
        FROM did_resources
        WHERE participant_context_id IS NULL
            AND did_document::text LIKE '%/participants/%';

        IF unresolved IS NOT NULL THEN
            RAISE WARNING 'EDC 0.17: DID documents with a participant endpoint and no participant_context_id, not rewritten by V20261116.4: %', unresolved;
        END IF;
    END IF;
END
$$;
