-- EDC 0.16.0 -> 0.17.0: tables only the issuer-service creates.
--
-- Derived from the DDL diff between the jars of 0.16.0 and 0.17.0. The new edc_participant_context_config
-- table is shared with the identity-hub and created by its set (V20261116.2), which is wired into this
-- runtime as well.
--
-- Idempotent: converges from either a 0.16 database or a freshly autocreated 0.17 one.

---- credential_definitions ----
-- NOT NULL with a default: existing rows are backfilled with an empty list, which is what a definition
-- that predates the column meant.

ALTER TABLE credential_definitions ADD COLUMN IF NOT EXISTS additional_context JSON NOT NULL DEFAULT '[]';
