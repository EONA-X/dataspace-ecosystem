-- EDC 0.16.0 -> 0.17.0: control-plane store tables.
--
-- Derived from the DDL diff between the jars of 0.16.0 and 0.17.0 (store modules of the control-plane
-- launcher). All changes are additive: nothing is dropped.
--
-- Every statement is idempotent, so this migration converges from either a 0.16 database or a
-- freshly autocreated 0.17 one.

---- edc_contract_agreement, edc_transfer_process ----
-- The claims of the counter-party are now kept with the agreement and the transfer. Nullable, no
-- default: rows created before 0.17 carry none.

ALTER TABLE edc_contract_agreement ADD COLUMN IF NOT EXISTS claims JSON;
ALTER TABLE edc_transfer_process ADD COLUMN IF NOT EXISTS claims JSON;

---- federated catalog stores ----
-- The federated catalog moved into the control-plane BOM in 0.17: its SQL stores are on the runtime
-- classpath now, and with edc.sql.schema.autocreate=false nothing else creates their tables.

CREATE TABLE IF NOT EXISTS edc_federated_catalog
(
    id                    VARCHAR PRIMARY KEY NOT NULL,
    catalog               JSON,
    marked                BOOLEAN DEFAULT FALSE
);

CREATE TABLE IF NOT EXISTS edc_target_node_directory
(
    id                      VARCHAR PRIMARY KEY NOT NULL,
    name                    VARCHAR NOT NULL,
    target_url              VARCHAR NOT NULL,
    supported_protocols     JSON
);

COMMENT ON COLUMN edc_target_node_directory.supported_protocols IS 'List<String> serialized as JSON';
