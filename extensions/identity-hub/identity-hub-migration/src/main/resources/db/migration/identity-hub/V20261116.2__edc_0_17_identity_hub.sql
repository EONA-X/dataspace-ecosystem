-- EDC 0.16.0 -> 0.17.0: identity-hub store tables.
--
-- New in 0.17.0: the per-participant configuration moves to its own table
-- (participantcontext-config-store-sql). Derived from the DDL diff between the jars of 0.16.0 and
-- 0.17.0.
--
-- This set runs in the issuer-service runtime too, which carries the same store.
--
-- Idempotent: converges from either a 0.16 database or a freshly autocreated 0.17 one.

CREATE TABLE IF NOT EXISTS edc_participant_context_config
(
    participant_context_id VARCHAR PRIMARY KEY NOT NULL, -- ID of the ParticipantContext
    created_date           BIGINT              NOT NULL, -- POSIX creation timestamp of the PC
    last_modified_date     BIGINT,                       -- POSIX timestamp of the last modified date
    entries                JSON DEFAULT '{}',            -- JSON object containing the configuration data
    private_entries        JSON DEFAULT '{}'             -- JSON object containing sensitive configuration data
);
