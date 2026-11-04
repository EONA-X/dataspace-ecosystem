# Domain Attestation Store SQL

## Purpose

PostgreSQL implementation of `DomainAttestationStore`, overriding the in-memory default of `domain-attestation-api`.

## Usage

Extension `SqlDomainAttestationStoreExtension` ("SQL Domain Attestation Store"). It provides `SqlDomainAttestationStore`
and registers `domain-attestation-schema.sql` with the `SqlSchemaBootstrapper`. An optional
`DomainAttestationStatements` service replaces the default `DomainAttestationPostgresDialectStatements`.

Table `domain_attestation`: `id` (PK, default `gen_random_uuid()`), `holder_id`, `domain`. Schema:
[`src/main/resources/domain-attestation-schema.sql`](src/main/resources/domain-attestation-schema.sql); diagram:
[`docs/domain_attestation.puml`](docs/domain_attestation.puml).

## Configuration

| Property | Default | Description | Source file |
|----------|---------|-------------|-------------|
| `edc.sql.store.domain.datasource` | `DataSourceRegistry.DEFAULT_DATASOURCE` | Datasource of the store | `src/main/java/org/eclipse/dse/issuerservice/store/sql/SqlDomainAttestationStoreExtension.java` |

## Behavior

- `save` binds only `holder_id` and `domain` in the INSERT (`DomainAttestationBaseSqlDialectStatements.getInsertTemplate`,
  `SqlDomainAttestationStore.insertInternal`). The database generates `id` with `gen_random_uuid()`; the id of the
  given `DomainAttestation` (the DTO id) is ignored. There is no duplicate-id check. Any SQL error is rethrown as
  `EdcPersistenceException`.
- In the PostgreSQL launcher, table creation is owned by Flyway (`issuer-service-migration`, script
  `V20260801.5`), not by the schema file. The schema file is registered with the `SqlSchemaBootstrapper`, which runs
  it only when `edc.sql.schema.autocreate=true` (default `false`, `SqlSchemaBootstrapperExtension` in EDC Connector
  `sql-bootstrapper`).

## Tests

`PostgresSqlDomainAttestationStoreTest` (`@ComponentTest`, `PostgresqlStoreSetupExtension`, extends
`DomainAttestationStoreTestBase`). `PostgresqlStoreSetupExtension` (EDC Connector `sql-test-fixtures`) starts a Testcontainers `postgres:17.3`
container, so Docker must be running; no external PostgreSQL is needed. Run:
`./gradlew :extensions:issuer-service:domain-attestation-store-sql:test`.

## References

- Domain README: [issuer-service](../README.md)
- SPI: [issuer-service-spi](../../../spi/issuer-service-spi/README.md)
- Migrations: [issuer-service-migration](../issuer-service-migration/README.md)
