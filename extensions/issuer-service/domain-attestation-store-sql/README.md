# Domain Attestation Store SQL

## Purpose

PostgreSQL implementation of `DomainAttestationStore`, overriding the in-memory default of `domain-attestation-api`.

## Usage

Extension `SqlDomainAttestationStoreExtension` ("SQL Domain Attestation Store"). It provides `SqlDomainAttestationStore`
and registers `domain-attestation-schema.sql` with the `SqlSchemaBootstrapper`. An optional
`DomainAttestationStatements` service replaces the default `DomainAttestationPostgresDialectStatements`.

Table `domain_attestation`: `id` (PK, default `gen_random_uuid()`), `holder_id`, `domain`. Schema:
`src/main/resources/domain-attestation-schema.sql`; diagram: `docs/domain_attestation.puml`.

## Configuration

| Property | Default | Description | Source file |
|----------|---------|-------------|-------------|
| `edc.sql.store.domain.datasource` | `DataSourceRegistry.DEFAULT_DATASOURCE` | Datasource of the store | `src/main/java/org/eclipse/dse/issuerservice/store/sql/SqlDomainAttestationStoreExtension.java` |

## Behavior

- `save` inserts without checking for an existing id; a duplicate surfaces as `EdcPersistenceException`.
- In the PostgreSQL launcher, table creation is owned by Flyway (`issuer-service-migration`, script
  `V20260801.5`), not by the schema file. Whether the bootstrapper still runs: `TODO: confirm`.

## Tests

`PostgresSqlDomainAttestationStoreTest` (`@ComponentTest`, `PostgresqlStoreSetupExtension`, extends
`DomainAttestationStoreTestBase`). It needs a PostgreSQL instance; setup details: `TODO: confirm`. Run:
`./gradlew :extensions:issuer-service:domain-attestation-store-sql:test`.

## References

- Domain README: [issuer-service](../README.md)
- SPI: [issuer-service-spi](../../../spi/issuer-service-spi/README.md)
- Migrations: [issuer-service-migration](../issuer-service-migration/README.md)
