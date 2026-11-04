# Issuer Service Migration

## Purpose

Flyway migrations for the issuer-service database: the EDC 0.14.0 baseline of the issuer-only SQL stores, the two
attestation tables, and the 0.15 delta. With `edc.sql.schema.autocreate=false`, these scripts create the tables
instead of the `SqlSchemaBootstrapper`.

## Usage

Extension `IssuerServiceMigrationExtension` ("Issuer Service Database Migration"), listed in
`META-INF/services/org.eclipse.edc.spi.system.ServiceExtension`. At `initialize` it registers one
`MigrationSet(moduleName, dataSourceName, location, shared = false)` with the injected `MigrationRegistry`, location
`classpath:db/migration/issuer-service`. The registry and the Flyway engine come from
[`flyway-core`](../../common/migration/flyway-core/README.md), which explains how the sets are applied and why the
migrations are written the way they are.

Used by `launchers/issuer-service/issuer-service-postgresql-hashicorpvault`, which also carries
[`identity-hub-migration`](../../identity-hub/identity-hub-migration/README.md) and
[`migration-shared`](../../common/migration/migration-shared/README.md).

## Configuration

| Property | Default | Description | Source file |
|----------|---------|-------------|-------------|
| `edc.migration.datasource.issuerservice` | `default` (`DataSourceRegistry.DEFAULT_DATASOURCE`) | Datasource the issuer-service migrations are applied to | `src/main/java/org/eclipse/dse/migration/issuerservice/IssuerServiceMigrationExtension.java` |

## Behavior

Scripts in `src/main/resources/db/migration/issuer-service`:

| Script | Tables |
|--------|--------|
| `V20260801.4__baseline_edc_0_14_0.sql` | Creates `holders`, `attestation_definitions`, `credential_definitions`, `edc_lease`, `edc_issuance_process`, `edc_jti_validation` (upstream IssuerService `v0.14.0` schemas, `CREATE TABLE IF NOT EXISTS`) |
| `V20260801.5__complete_0_14_0_baseline_legacy_tables.sql` | Creates `membership_attestation` and `domain_attestation` (copied from the two `-store-sql` schema files) |
| `V20260805.2__edc_0_15_issuer_service.sql` | 0.15 delta on `holders` and `edc_issuance_process` only |

- Every `CREATE TABLE` uses `IF NOT EXISTS`, so the baseline is a no-op on an existing 0.14 database.
- The header comment of `V20260801.4` says `edc_lease` is not repeated there, but the script does create it
  (`CREATE TABLE IF NOT EXISTS edc_lease`). The `lease_lease_id_uindex` index is guarded: it is created only while
  `edc_lease.lease_id` still exists, because the shared migration (`V20260804.1__recreate_edc_lease.sql` in
  `migration-shared`) reshapes `edc_lease` and may run first.
- The issuer-service database also holds `credential_resource`, `keypair_resource` and `edc_sts_client`. Those come
  from store modules shared with the identity-hub and are migrated by `identity-hub-migration`, not here.

0.15 delta (`V20260805.2`):

| Table | 0.15 change |
|-------|-------------|
| `holders` | `anonymous BOOLEAN NOT NULL DEFAULT FALSE`, `properties JSON DEFAULT '{}'` |
| `edc_issuance_process` | `lease_id` dropped, along with its FK to `edc_lease` |

Both `holders` columns carry a default, so they are added in a single statement each and existing rows are backfilled
by the default rather than by an `UPDATE`. `anonymous` marks holders created on the fly by a credential request: rows
that predate 0.15 were all created explicitly, so `FALSE` is the correct value for them and not merely a safe one.

The 0.15 delta is not ported from MR !69, which only covered the control-plane and data-plane. It was derived from
the DDL diff between the upstream tags `v0.14.0` and `v0.15.0` of the IdentityHub repository.

## Tests

`src/test/java/org/eclipse/dse/migration/issuerservice/IssuerServiceMigrationExtensionTest.java`: checks that the
extension registers datasource `default` and location `classpath:db/migration/issuer-service`, that `.sql` scripts
exist at that location, and that the extension is declared for `ServiceLoader`. It does not run the scripts against a
database. Run: `./gradlew :extensions:issuer-service:issuer-service-migration:test`.

## References

- Flyway engine: [flyway-core](../../common/migration/flyway-core/README.md)
- Shared tables: [identity-hub-migration](../../identity-hub/identity-hub-migration/README.md),
  [migration-shared](../../common/migration/migration-shared/README.md)
- Domain README: [issuer-service](../README.md)
