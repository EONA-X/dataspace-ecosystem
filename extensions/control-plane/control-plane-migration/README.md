# Control Plane Migration

## Purpose

Flyway migrations for the control-plane store tables: `edc_transfer_process`,
`edc_contract_negotiation`, `edc_contract_agreement`, `edc_policy_monitor`, `edc_asset`,
`edc_policydefinitions`, `edc_contract_definitions`, `edc_edr_entry`, `edc_data_plane_instance`,
`edc_jti_validation` and `edc_agreement_retirement`.

The 0.14.0 baseline also declares `edc_lease`, in its original 0.14 shape, once per upstream module
that ships it. Only the 0.15 reshape of `edc_lease` (drop and recreate with a composite key) lives in
`migration-shared`, because several modules declare the table.

## Usage

Extension: `org.eclipse.dse.migration.controlplane.ControlPlaneMigrationExtension` ("Control Plane
Database Migration"). In `initialize()` it registers a non-shared `MigrationSet` with location
`classpath:db/migration/control-plane` in the injected `MigrationRegistry`; `flyway-core` applies it.
Its module name is also the runtime's barrier signal key. Used by
`launchers/control-plane/control-plane-postgresql-hashicorpvault` (`runtimeOnly`).

## Configuration

| Property | Default | Description | Source file |
|---|---|---|---|
| `edc.migration.datasource.controlplane` | `default` (`DataSourceRegistry.DEFAULT_DATASOURCE`) | Datasource the control-plane migrations are applied to. | `src/main/java/org/eclipse/dse/migration/controlplane/ControlPlaneMigrationExtension.java` |

## Behavior

### Content

Scripts in `src/main/resources/db/migration/control-plane/`:

| Script | Tables |
|---|---|
| `V20260801.1__baseline_edc_0_14_0.sql` | Baseline for `edc.sql.schema.autocreate=false` (ticket #605): the upstream v0.14.0 DDL, copied verbatim. Creates `edc_transfer_process`, `edc_contract_negotiation`, `edc_contract_agreement`, `edc_policy_monitor`, `edc_asset`, `edc_policydefinitions`, `edc_contract_definitions`, `edc_edr_entry`, `edc_data_plane_instance`, `edc_jti_validation` and `edc_lease` (0.14 shape). |
| `V20260801.6__complete_0_14_0_baseline_legacy_tables.sql` | Creates `edc_agreement_retirement`, missed by the first baseline. Copied from `retirement-evaluation-store-sql`. |
| `V20260804.2__edc_0_15_control_plane.sql` | EDC 0.14.0 to 0.15.0 deltas on `edc_transfer_process`, `edc_contract_negotiation`, `edc_contract_agreement`, `edc_policy_monitor`, `edc_asset`, `edc_policydefinitions`, `edc_contract_definitions` and `edc_edr_entry`. |

- `V20260804.2__edc_0_15_control_plane.sql` — EDC 0.14.0 → 0.15.0, ported from the manual
  migration script originally proposed in MR !69 (superseded by this Flyway migration, no
  longer in the repo).

### Deviations from the !69 script

Two index statements have no counterpart in the source script. They were added because the
convergence test compares indexes, and without them a migrated database does not match a freshly
autocreated 0.15 one:

- `CREATE INDEX IF NOT EXISTS contract_negotiation_agreement_id_index` — new in 0.15.0. The upstream
  DDL only creates it on a database that does not have the table yet, so an existing database never
  gets it. Missing it costs a sequential scan on agreement lookups, silently.
- `DROP INDEX IF EXISTS transfer_process_id_uindex` — dropped upstream in 0.15.0, redundant with the
  primary key index on the same column.

The `UNIQUE` constraint on `edc_contract_agreement` is also guarded differently: the source script
adds it unconditionally, which fails on a database that already has it. See the comment in the
migration.

The `participant_context_id` backfills use the `${participantContextId}` placeholder, resolved from
`edc.participant.id`. This assumes the database holds data for exactly one participant — true for
every DSE deployment as of this writing. The pre-0.15 schema recorded no participant id anywhere, so
a wrong value cannot be detected from the data.

## Tests

`src/test/java/org/eclipse/dse/migration/controlplane/ControlPlaneMigrationExtensionTest.java`: the
registered location holds the scripts, and the extension is declared for `ServiceLoader`. Run with
`./gradlew :extensions:control-plane:control-plane-migration:test`. The scripts themselves are
exercised by the PostgreSQL tests of `flyway-core`.

## References

- Domain README: `extensions/control-plane/README.md` is planned and does not exist yet.
- [flyway-core](../../common/migration/flyway-core/README.md): migration conventions.
- [migration-shared](../../common/migration/migration-shared/README.md): the `edc_lease` reshape.
