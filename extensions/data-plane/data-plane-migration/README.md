# Data Plane Migration

## Purpose

Flyway migrations for the data-plane store tables: `edc_data_plane`, `edc_data_plane_instance`,
`edc_edr_entry`, `edc_accesstokendata`, plus `edc_telemetry_record`.

The 0.14.0 baseline also declares `edc_lease`, in its original 0.14 shape. Only the 0.15 reshape of
`edc_lease` (drop and recreate with a composite key) lives in `migration-shared`, because several
modules declare the table.

`edc_telemetry_record` is DSE's own store (`extensions/common/store/sql/telemetry-store-sql`),
migrated here because the table lives in the data-plane database. It belongs in a telemetry migration
module — to be moved when the remaining store modules get their migration sets (follow-up ticket to
#605).

## Usage

Extension: `org.eclipse.dse.migration.dataplane.DataPlaneMigrationExtension` ("Data Plane Database
Migration"). In `initialize()` it registers a non-shared `MigrationSet` with location
`classpath:db/migration/data-plane` in the injected `MigrationRegistry`; `flyway-core` applies it. Its
module name is also the runtime's barrier signal key. Used by
`launchers/data-plane/data-plane-postgresql-hashicorpvault` (`runtimeOnly`).

## Configuration

| Property | Default | Description | Source file |
|---|---|---|---|
| `edc.migration.datasource.dataplane` | `default` (`DataSourceRegistry.DEFAULT_DATASOURCE`) | Datasource the data-plane migrations are applied to. | `src/main/java/org/eclipse/dse/migration/dataplane/DataPlaneMigrationExtension.java` |

## Behavior

### Content

Scripts in `src/main/resources/db/migration/data-plane/`:

- `V20260801.2__baseline_edc_0_14_0.sql`: baseline for `edc.sql.schema.autocreate=false` (ticket
  #605). The upstream v0.14.0 DDL plus DSE's `telemetry-record-schema.sql`, copied verbatim. Creates
  `edc_data_plane`, `edc_edr_entry`, `edc_telemetry_record`, `edc_accesstokendata` and `edc_lease`
  (0.14 shape).
- `V20260804.3__edc_0_15_data_plane.sql` — EDC 0.14.0 → 0.15.0, ported from the manual
  migration script originally proposed in MR !69 (superseded by this Flyway migration, no
  longer in the repo). It alters `edc_data_plane`, `edc_edr_entry`, `edc_telemetry_record`, and
  `edc_data_plane_instance` only when that table exists.

See `extensions/common/migration/flyway-core/README.md` for the migration conventions.

## Tests

`src/test/java/org/eclipse/dse/migration/dataplane/DataPlaneMigrationExtensionTest.java`: the
registered location holds the scripts, and the extension is declared for `ServiceLoader`. Run with
`./gradlew :extensions:data-plane:data-plane-migration:test`. The scripts themselves are exercised by
the PostgreSQL tests of `flyway-core`.

## References

- Domain README: `extensions/data-plane/README.md` is planned and does not exist yet.
- [flyway-core](../../common/migration/flyway-core/README.md): migration conventions.
- [migration-shared](../../common/migration/migration-shared/README.md): the `edc_lease` reshape.
