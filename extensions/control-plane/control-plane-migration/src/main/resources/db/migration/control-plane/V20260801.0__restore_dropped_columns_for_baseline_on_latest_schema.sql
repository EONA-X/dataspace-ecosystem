-- Lets the frozen 0.14 baseline (V20260801.1) replay on a schema the runtime autocreated with EDC 0.16.
--
-- The baseline comments the three provisioner columns of edc_transfer_process, which 0.16 dropped, so on a
-- table autocreated in the 0.16 shape it fails with 'column "resource_manifest" does not exist'. This runs
-- first (lowest version) and puts the columns back only when the baseline is still pending; V20261113.1 then
-- drops them again, empty, in the same run.
--
-- A database that already holds the baseline in its history is left alone, so the columns 0.16 dropped
-- are never brought back on it.

DO $$
BEGIN
    IF EXISTS (SELECT 1
               FROM flyway_schema_history
               WHERE version = '20260801.1'
                 AND success) THEN
        RETURN;
    END IF;

    IF EXISTS (SELECT 1
               FROM information_schema.tables
               WHERE table_name = 'edc_transfer_process'
                 AND table_schema = current_schema()) THEN
        ALTER TABLE edc_transfer_process ADD COLUMN IF NOT EXISTS resource_manifest JSON;
        ALTER TABLE edc_transfer_process ADD COLUMN IF NOT EXISTS provisioned_resource_set JSON;
        ALTER TABLE edc_transfer_process ADD COLUMN IF NOT EXISTS deprovisioned_resources JSON;
    END IF;
END
$$;
