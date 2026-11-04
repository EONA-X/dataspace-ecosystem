# Shared Migration Flyway

## Purpose

Migrations for database objects that no single store module owns, because several upstream modules
declare them with `CREATE TABLE IF NOT EXISTS`.

## Usage

Class: `org.eclipse.dse.migration.shared.SharedMigrationExtension` ("Shared Database Migration"). In
`initialize()` it registers a `MigrationSet` with location `classpath:db/migration/shared` and
`shared = true` in the `MigrationRegistry`. `flyway-core` applies it.

The scripts are Flyway-versioned (`V<version>__<name>.sql`). The module keeps a neutral name because it
is one of the migration *sets*, alongside `control-plane-migration` and the others, not part of the engine.

Today that means `edc_lease`, declared with `CREATE TABLE IF NOT EXISTS` by nine schemas (header of
`V20260804.1__recreate_edc_lease.sql`): the upstream contract-negotiation, transfer-process,
data-plane, data-plane-instance, policy-monitor, credential-offer, holder-credential-request and
issuance-process stores, plus DSE's own `telemetry-record-schema.sql` (`telemetry-store-sql`). Several
of them reach the launchers through the SQL BOMs (for example `controlplane-feature-sql-bom`), not
through an explicit dependency.

Every launcher writing to a database that holds such an object depends on **this** module. It must
never be copy-pasted per launcher: divergent copies produce different Flyway checksums against the
shared history table, and the second runtime to start fails its boot.

## Behavior

### When a table belongs here

Multi-module `CREATE TABLE IF NOT EXISTS` alone is not enough to justify moving a table here --
`edc_jti_validation` (control-plane, identity-hub, issuer-service) and `edc_edr_entry`
(control-plane, data-plane) are both declared by more than one module's baseline and stay put,
because every one of those declarations is a plain, idempotent `CREATE TABLE IF NOT EXISTS`: any
runtime can run it in any order, no coordination needed.

`edc_lease` moved here because a migration on it needs to be **destructive** (see
`V20260804.1__recreate_edc_lease.sql`: `DROP TABLE ... CASCADE` then recreate with a different
primary key). A drop-and-recreate is only safe once every runtime that still holds a pending,
checksum-frozen migration against the old shape has finished applying it -- otherwise that runtime's
migration can fail, or worse, silently target a table that no longer matches what it expected. That
is what `MigrationBarrier` enforces (see `flyway-core/README.md`), and why the table needs to live in
one Flyway-versioned set every dependent runtime shares, instead of N independent copies.

So the actual test is: **multi-module ownership** (no single module can make the call alone) **and**
a migration on it that is not naturally idempotent (drop, rename, incompatible constraint change,
etc.). A table that only ever gets `IF NOT EXISTS`'d has no such moment to coordinate, so it can stay
declared independently in each owning module even if several of them declare it.

## Configuration

| Property | Default | Description | Source file |
|----------|---------|-------------|-------------|
| `edc.migration.datasource.shared` | `default` (`DataSourceRegistry.DEFAULT_DATASOURCE`) | Datasource the shared migrations are applied to. | `src/main/java/org/eclipse/dse/migration/shared/SharedMigrationExtension.java` |

## Tests

`src/test/java/org/eclipse/dse/migration/shared/SharedMigrationExtensionTest.java`. Run with
`./gradlew :extensions:common:migration:migration-shared:test`.

## References

- Domain README: [common](../../README.md).
- [flyway-core](../flyway-core/README.md): migration conventions, barrier and rationale.
