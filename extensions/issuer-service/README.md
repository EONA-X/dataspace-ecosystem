# Issuer Service

## Purpose

The issuer-service domain is the dataspace's credential issuer. Issuer operators record two kinds of attestations
(`MembershipAttestation` and `DomainAttestation`) through a REST API, store them (in memory or in PostgreSQL), and the
upstream EDC IdentityHub issuer engine turns them into `MembershipCredential` and `DomainCredential` verifiable
credentials when a holder requests them.

This README is the domain README of `extensions/issuer-service`; it links the module READMEs. The credential model, policy checks and the full issuance flow are in
[docs/credentials/README.md](../../docs/credentials/README.md); they are linked here, not repeated.

## Architecture and modules

Each attestation is a pair of modules: an `-api` module (REST controller plus an in-memory default store, registered
with `@Provider(isDefault = true)`) and a `-store-sql` module that overrides the default with a PostgreSQL store.

| Module | Role |
|--------|------|
| [`spi/issuer-service-spi`](../../spi/issuer-service-spi/README.md) | `DomainAttestation`, `MembershipAttestation` records and the `DomainAttestationStore` / `MembershipAttestationStore` interfaces (query, findById, save, update, deleteById), plus store test bases in testFixtures |
| [`extensions/issuer-service/domain-attestation-api`](domain-attestation-api/README.md) | REST API for domain attestations, `authorized.domain.issuance` check, in-memory default store |
| [`extensions/issuer-service/domain-attestation-store-sql`](domain-attestation-store-sql/README.md) | PostgreSQL store for table `domain_attestation` (schema `domain-attestation-schema.sql`, diagrams in `docs/`) |
| [`extensions/issuer-service/membership-attestation-api`](membership-attestation-api/README.md) | REST API for membership attestations, in-memory default store, `FilteringCredentialStore` wrapper |
| [`extensions/issuer-service/membership-attestation-store-sql`](membership-attestation-store-sql/README.md) | PostgreSQL store for table `membership_attestation` (schema `membership-attestation-schema.sql`, diagrams in `docs/`) |
| [`extensions/issuer-service/issuer-service-migration`](issuer-service-migration/README.md) | Flyway migrations: `V20260801.4` (0.14.0 baseline: `holders`, `attestation_definitions`, `credential_definitions`, `edc_lease`, `edc_issuance_process`, `edc_jti_validation`), `V20260801.5` (`membership_attestation`, `domain_attestation`), `V20260805.2` (0.15 delta on `holders` and `edc_issuance_process`) |
| `launchers/issuer-service` | Parent of the two launcher modules below (`build.gradle.kts` only) |
| [`launchers/issuer-service/issuer-service-base`](../../launchers/issuer-service/issuer-service-base/README.md) | Runtime with both attestation API modules, the EDC issuer service BOM and in-memory stores |
| [`launchers/issuer-service/issuer-service-postgresql-hashicorpvault`](../../launchers/issuer-service/issuer-service-postgresql-hashicorpvault/README.md) | Shadow jar and Docker image: adds both SQL stores, the SQL BOM, HashiCorp Vault and the Flyway modules |

Source roots differ per module: `org.eclipse.dse.spi.issuerservice` (SPI), `org.eclipse.edc.issuerservice` (api
modules), `org.eclipse.dse.issuerservice.store.sql` (SQL stores).

### API surface

Both controllers are registered on the `ISSUERADMIN` web context (`IssuerServiceCoreExtension` in
`extensions/issuer-service/membership-attestation-api`). Base paths, relative to the context path:

| Base path | Controller |
|-----------|------------|
| `{Versions.UNSTABLE}/participants/{participantContextId}/attestation-membership` | `extensions/issuer-service/membership-attestation-api/src/main/java/org/eclipse/edc/issuerservice/api/MembershipAttestationApiController.java` |
| `{Versions.UNSTABLE}/participants/{participantContextId}/attestation-domain` | `extensions/issuer-service/domain-attestation-api/src/main/java/org/eclipse/edc/issuerservice/api/DomainAttestationApiController.java` |

Operations on each: `POST` (create, `201` with the id of the request body), `PUT` (update), `DELETE /{id}`,
`POST /request` (query with a `QuerySpec`). Notes verified in the controllers:

- Domain create and update throw `NotAuthorizedException` when `authorized.domain.issuance` is empty or differs from the
  request's `domain`. EDC maps it to HTTP `403` (`EdcApiExceptionMapper` in Connector `jersey-core`).
- Domain create returns the request id, but both domain stores generate their own id, so the returned id is not the
  stored one (see [domain-attestation-api](domain-attestation-api/README.md)).
- Membership create and update both set `membershipStartDate` to `Instant.now()` and default `groups` to an empty list.
- `participantContextId` is accepted in the path but not used by either controller.
- `Versions.UNSTABLE` is `/v1alpha` (`Versions.java` in IdentityHub `issuer-admin-api-configuration`).

### Storage

SQL stores write `domain_attestation` and `membership_attestation`. `groups` is stored as a JSON string. Both store
extensions accept an optional `Statements` override and default to the PostgreSQL dialect. Tables are created by the
Flyway script `V20260801.5__complete_0_14_0_baseline_legacy_tables.sql` in `issuer-service-migration`.

### Other points

- `FilteredCredentialStoreExtension` provides a `FilteringCredentialStore` (`isDefault = false`) wrapping the
  `CredentialStore`. Its `create` returns success without persisting when the credential `rawVc` is null or empty
  (`extensions/issuer-service/membership-attestation-api/src/main/java/org/eclipse/edc/issuerservice/FilteringCredentialStore.java`).
  It is the active `CredentialStore` at runtime. It and upstream `SqlCredentialStoreExtension` are both non-default
  providers. Because it injects `CredentialStore`, EDC boots it after the SQL extension, so it receives the SQL store as
  its delegate and its `registerService` call replaces it. Every extension that injects `CredentialStore` depends on
  both providers and boots after them, so it gets the filtering store (upstream `DependencyGraph`, `ServiceProvider`,
  `ExtensionLifecycleManager` in `core/common/boot`).
- `IssuerServiceCoreExtension` and `DomainIssuerServiceCoreExtension` both declare the extension name
  "Issuer Service Core". The duplicate is harmless to document but may confuse logs; it is not changed here.

## Configuration

| Property | Default | Description | Source file |
|----------|---------|-------------|-------------|
| `authorized.domain.issuance` | none (`required = false`) | The single domain this issuer may attest | `extensions/issuer-service/domain-attestation-api/src/main/java/org/eclipse/edc/issuerservice/DomainIssuerServiceCoreExtension.java` |
| `edc.sql.store.domain.datasource` | `DataSourceRegistry.DEFAULT_DATASOURCE` | Datasource of the SQL domain attestation store | `extensions/issuer-service/domain-attestation-store-sql/src/main/java/org/eclipse/dse/issuerservice/store/sql/SqlDomainAttestationStoreExtension.java` |
| `edc.sql.store.membership.datasource` | `DataSourceRegistry.DEFAULT_DATASOURCE` | Datasource of the SQL membership attestation store | `extensions/issuer-service/membership-attestation-store-sql/src/main/java/org/eclipse/dse/issuerservice/store/sql/SqlMembershipAttestationStoreExtension.java` |
| `edc.migration.datasource.issuerservice` | `default` | Datasource the issuer-service Flyway migrations run on | `extensions/issuer-service/issuer-service-migration/src/main/java/org/eclipse/dse/migration/issuerservice/IssuerServiceMigrationExtension.java` |
| `WEB_HTTP_PORT` | `8080` | Default web context (port) | `launchers/issuer-service/issuer-service-postgresql-hashicorpvault/Dockerfile` |
| `WEB_HTTP_PATH` | `/api` | Default web context (path) | `launchers/issuer-service/issuer-service-postgresql-hashicorpvault/Dockerfile` |
| `WEB_HTTP_ISSUERADMIN_PORT` | `8181` | Issuer admin API (attestation endpoints) (port) | `launchers/issuer-service/issuer-service-postgresql-hashicorpvault/Dockerfile` |
| `WEB_HTTP_ISSUERADMIN_PATH` | `/api/issueradmin` | Issuer admin API (attestation endpoints) (path) | `launchers/issuer-service/issuer-service-postgresql-hashicorpvault/Dockerfile` |
| `WEB_HTTP_ISSUANCE_PORT` | `8282` | Issuance API (port) | `launchers/issuer-service/issuer-service-postgresql-hashicorpvault/Dockerfile` |
| `WEB_HTTP_ISSUANCE_PATH` | `/api/issuance` | Issuance API (path) | `launchers/issuer-service/issuer-service-postgresql-hashicorpvault/Dockerfile` |
| `WEB_HTTP_ATTESTATION_PORT` | `8383` | Context `attestation` (port); no effect: no module registers a context named `attestation` and EDC opens only registered contexts (`JettyExtension` registers only `default`); the attestation endpoints are on `issueradmin` | `launchers/issuer-service/issuer-service-postgresql-hashicorpvault/Dockerfile` |
| `WEB_HTTP_ATTESTATION_PATH` | `/api/attestation` | Context `attestation` (path); no effect: no module registers a context named `attestation` and EDC opens only registered contexts (`JettyExtension` registers only `default`); the attestation endpoints are on `issueradmin` | `launchers/issuer-service/issuer-service-postgresql-hashicorpvault/Dockerfile` |
| `WEB_HTTP_STS_PORT` | `8484` | Secure token service (port) | `launchers/issuer-service/issuer-service-postgresql-hashicorpvault/Dockerfile` |
| `WEB_HTTP_STS_PATH` | `/api/sts` | Secure token service (path) | `launchers/issuer-service/issuer-service-postgresql-hashicorpvault/Dockerfile` |
| `WEB_HTTP_STATUSLIST_PORT` | `9999` | Status list (port) | `launchers/issuer-service/issuer-service-postgresql-hashicorpvault/Dockerfile` |
| `WEB_HTTP_STATUSLIST_PATH` | `/api/statuslist` | Status list (path) | `launchers/issuer-service/issuer-service-postgresql-hashicorpvault/Dockerfile` |

Launchers carry no `application.properties`; deployed values are set at deployment. The attestation definitions
use datasources named `membership` and `domain`, so the deployment must configure `edc.datasource.membership.*` and
`edc.datasource.domain.*` (resolved by name by upstream `DatabaseAttestationSource`).

## Main flows

### Membership attestation to credential issuance

1. An operator calls `POST .../attestation-membership` on the issuer admin context. The controller stores a
   `MembershipAttestation` row (`membership_attestation` with the SQL store, memory otherwise).
2. A holder requests a credential from the issuance API.
3. The upstream issuer engine reads the row through an attestation definition and signs a `MembershipCredential`.
   The engine and the attestation source live in upstream EDC IdentityHub, not in this repository: attestation type
   `database` (`issuerservice-database-attestations`, `DatabaseAttestationSource`, added by
   `launchers/issuer-service/issuer-service-base/build.gradle.kts` as `libs.edc.issuerservice.db.attestations`). It
   runs `SELECT * FROM <tableName> WHERE <idColumn> = ?` with the holder's participant context id (`idColumn` defaults
   to `holder_id`). The attestation and credential definitions are data, created through the issuer admin API at
   deployment (the system tests create them in `AbstractAuthority`), not code.

### Domain attestation to credential issuance

1. An operator calls `POST .../attestation-domain`. The controller rejects the request unless `domain` equals
   `authorized.domain.issuance`, then stores a `DomainAttestation` row (`domain_attestation`).
2. A holder requests a credential; the upstream engine reads the row through the same `database` attestation type
   (table `domain_attestation`) and signs a `DomainCredential`.

The REST call never signs a credential. Claim mappings, definitions and the combined flow:
[docs/credentials/flows/attestation-issuance.md](../../docs/credentials/flows/attestation-issuance.md). Both flows
are short and stay inline, so no `flows/` directory is needed.

## Operations

- Migrations: Flyway, location `classpath:db/migration/issuer-service`, scripts `V20260801.4` (0.14.0 baseline),
  `V20260801.5` (legacy tables, including both attestation tables) and `V20260805.2` (0.15 changes). The
  postgresql-hashicorpvault launcher also loads `identity-hub-migration` and `migration-shared`.
  `launchers/issuer-service/issuer-service-postgresql-hashicorpvault/build.gradle.kts` states that
  `edc.sql.schema.autocreate` is false and the baseline owns table creation.
- Image: built from `launchers/issuer-service/issuer-service-postgresql-hashicorpvault/Dockerfile`, which sets
  `HEALTHCHECK NONE`; no health-check endpoint is documented here.
- Changing `authorized.domain.issuance` needs a restart (read at startup).
- Troubleshooting: a domain create or update rejected with "domain is not authorized to be issued" means
  `authorized.domain.issuance` is empty or different from the request's `domain`.

## References

- [docs/credentials/README.md](../../docs/credentials/README.md) and
  [flows/attestation-issuance.md](../../docs/credentials/flows/attestation-issuance.md): credential model, policies, issuance.
- [issuer-service-migration README](issuer-service-migration/README.md).
- Test fixture provisioning of definitions: `system-tests/runner/src/testFixtures/java/org/eclipse/edc/test/system/AbstractAuthority.java`.
