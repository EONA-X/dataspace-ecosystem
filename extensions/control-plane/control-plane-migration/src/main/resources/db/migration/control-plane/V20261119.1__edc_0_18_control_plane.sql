-- EDC 0.17.0 -> 0.18.1: control-plane store tables.
--
-- Derived from the DDL diff between the jars of 0.17.0 and 0.18.1 (store modules of the control-plane
-- launcher): edc_transfer_process gets one column, nothing else changes.
--
-- Idempotent, so this migration converges from either a 0.17 database or a freshly autocreated 0.18 one.

---- edc_transfer_process ----
-- Whether the data address of the transfer belongs to the owner of the asset. Rows created before
-- 0.18 get FALSE, the value 0.18 itself stores by default.

ALTER TABLE edc_transfer_process ADD COLUMN IF NOT EXISTS data_address_owner BOOLEAN DEFAULT FALSE;
