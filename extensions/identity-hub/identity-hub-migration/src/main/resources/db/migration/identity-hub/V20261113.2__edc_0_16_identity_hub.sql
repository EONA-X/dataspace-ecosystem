-- EDC 0.15.0 -> 0.16.0: identity-hub store tables.
--
-- Derived from the upstream tags v0.15.0 and v0.16.0 of Connector and IdentityHub. In 0.16.0 the
-- participant_context table is owned by the Connector store (participantcontext-store-sql), and the
-- IdentityHub model (IdentityHubParticipantContext) keeps its extra fields in the 'properties' JSON:
--   did             -> identity (column)
--   roles           -> properties.roles
--   api_token_alias -> properties.apiTokenAlias (the builder rejects a context without it)
--
-- This set runs in the issuer-service runtime too, so it is a no-op when participant_context holds the
-- 0.16 shape already or does not exist.
--
-- Every statement is idempotent, so this migration converges from either a 0.15 database or a
-- freshly autocreated 0.16 one.

DO $$
DECLARE
    pending_rows BIGINT;
BEGIN
    IF NOT EXISTS (SELECT 1
                   FROM information_schema.columns
                   WHERE table_name = 'participant_context'
                     AND column_name = 'api_token_alias'
                     AND table_schema = current_schema()) THEN
        -- Not a 0.15 shape: either no table, or already the 0.16 one.
        RETURN;
    END IF;

    ALTER TABLE participant_context ADD COLUMN IF NOT EXISTS identity VARCHAR;

    -- The identity of a 0.15 participant is its DID.
    UPDATE participant_context SET identity = did WHERE identity IS NULL;

    -- Move the two fields that now live in 'properties'. The || keeps any key already present on the right
    -- side, so a row migrated twice, or created by 0.16, is left alone.
    UPDATE participant_context
    SET properties = (jsonb_build_object(
            'apiTokenAlias', api_token_alias,
            'roles', COALESCE(roles::jsonb, '[]'::jsonb))
        || COALESCE(properties::jsonb, '{}'::jsonb))::json;

    -- The 0.16 columns are NOT NULL / UNIQUE. A row without a DID cannot be given an identity, and guessing
    -- one would be silent: stop here instead of dropping the only copy of the data.
    SELECT count(*) INTO pending_rows FROM participant_context WHERE identity IS NULL;
    IF pending_rows > 0 THEN
        RAISE EXCEPTION 'EDC 0.16 migration refused: % participant_context row(s) have no DID, so no identity '
            'can be derived. Fix or delete them before migrating.', pending_rows;
    END IF;

    ALTER TABLE participant_context ALTER COLUMN identity SET NOT NULL;
    IF NOT EXISTS (SELECT 1
                   FROM pg_constraint c
                            JOIN pg_class t ON t.oid = c.conrelid
                   WHERE t.relname = 'participant_context'
                     AND c.contype = 'u'
                     AND (SELECT array_agg(a.attname::text)
                          FROM unnest(c.conkey) AS k
                                   JOIN pg_attribute a ON a.attrelid = t.oid AND a.attnum = k) = ARRAY ['identity']) THEN
        ALTER TABLE participant_context ADD UNIQUE (identity);
    END IF;

    -- Their values are in 'identity' and 'properties' now.
    ALTER TABLE participant_context DROP COLUMN api_token_alias;
    ALTER TABLE participant_context DROP COLUMN IF EXISTS did;
    ALTER TABLE participant_context DROP COLUMN IF EXISTS roles;
END
$$;
