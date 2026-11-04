# Membership Attestation Store SQL

## Purpose

PostgreSQL implementation of `MembershipAttestationStore`, overriding the in-memory default of
`membership-attestation-api`.

## Usage

Extension `SqlMembershipAttestationStoreExtension` ("SQL Membership Attestation Store"). It provides
`SqlMembershipAttestationStore` and registers `membership-attestation-schema.sql` with the `SqlSchemaBootstrapper`. An
optional `MembershipAttestationStatements` service replaces the default `PostgresDialectStatements`.

Table `membership_attestation`: `id` (PK, default `gen_random_uuid()`), `holder_id`, `name`, `membership_type`,
`membership_start_date` (default `now()`), `groups` (default `[]`, JSON string). Schema:
[`src/main/resources/membership-attestation-schema.sql`](src/main/resources/membership-attestation-schema.sql);
diagram: [`docs/er.puml`](docs/er.puml), [`docs/er.png`](docs/er.png).

## Configuration

| Property | Default | Description | Source file |
|----------|---------|-------------|-------------|
| `edc.sql.store.membership.datasource` | `DataSourceRegistry.DEFAULT_DATASOURCE` | Datasource of the store | `src/main/java/org/eclipse/dse/issuerservice/store/sql/SqlMembershipAttestationStoreExtension.java` |

## Behavior

- `save` returns `alreadyExists` when the id exists; `update` and `deleteById` return `notFound` otherwise.
- In the PostgreSQL launcher, table creation is owned by Flyway (`issuer-service-migration`, script
  `V20260801.5`), not by the schema file. The schema file is registered with the `SqlSchemaBootstrapper`, which runs
  it only when `edc.sql.schema.autocreate=true` (default `false`, `SqlSchemaBootstrapperExtension` in EDC Connector
  `sql-bootstrapper`).

## Tests

`PostgresMembershipAttestationStoreTest` (`@ComponentTest`, `PostgresqlStoreSetupExtension`), extends
`MembershipAttestationStoreTestBase`. `PostgresqlStoreSetupExtension` (EDC Connector `sql-test-fixtures`) starts a
Testcontainers `postgres:17.3` container, so Docker must be running; no external PostgreSQL is needed. Run: `./gradlew :extensions:issuer-service:membership-attestation-store-sql:test`.

## References

- Domain README: [issuer-service](../README.md)
- SPI: [issuer-service-spi](../../../spi/issuer-service-spi/README.md)
- Migrations: [issuer-service-migration](../issuer-service-migration/README.md)
