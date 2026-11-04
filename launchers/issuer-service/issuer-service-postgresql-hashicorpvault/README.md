# Issuer Service PostgreSQL HashiCorp Vault

## Purpose

Final runtime of the issuer service: shadow jar and Docker image backed by PostgreSQL and HashiCorp Vault. This page
lists what the runtime contains and every setting those modules read.

## Usage

`build.gradle.kts` (plugins `application`, `shadow`; main class `org.eclipse.edc.boot.system.runtime.BaseRuntime`; jar
`issuer-service-postgresql-hashicorpvault.jar`; image from `Dockerfile`: Temurin 21 JRE on Alpine, non-root `appuser`,
`HEALTHCHECK NONE`). Versions below: EDC `0.15.0` (`gradle/libs.versions.toml`).

### Modules of this repository on the runtime classpath

Resolved with `./gradlew :launchers:issuer-service:issuer-service-postgresql-hashicorpvault:dependencies --configuration runtimeClasspath`.

| Module | Brought by | Role |
|--------|-----------|------|
| [`launchers/issuer-service/issuer-service-base`](../issuer-service-base/README.md) | this launcher | Base runtime, see below |
| [`extensions/issuer-service/membership-attestation-api`](../../../extensions/issuer-service/membership-attestation-api/README.md) | base | Membership attestation REST API, in-memory store |
| [`extensions/issuer-service/domain-attestation-api`](../../../extensions/issuer-service/domain-attestation-api/README.md) | base | Domain attestation REST API, in-memory store |
| [`extensions/common/vc-revocation-patch`](../../../extensions/common/vc-revocation-patch/README.md) | base | Disables revocation checks |
| [`extensions/common/participant-context-single-vault-seed`](../../../extensions/common/participant-context-single-vault-seed/README.md) | base | Single participant context, vault seeding |
| [`extensions/issuer-service/membership-attestation-store-sql`](../../../extensions/issuer-service/membership-attestation-store-sql/README.md) | this launcher | PostgreSQL membership store (overrides in-memory) |
| [`extensions/issuer-service/domain-attestation-store-sql`](../../../extensions/issuer-service/domain-attestation-store-sql/README.md) | this launcher | PostgreSQL domain store (overrides in-memory) |
| [`extensions/common/migration/flyway-core`](../../../extensions/common/migration/flyway-core/README.md) | this launcher | Flyway engine |
| [`extensions/common/migration/migration-shared`](../../../extensions/common/migration/migration-shared/README.md) | this launcher | Migration set for `edc_lease` |
| [`extensions/issuer-service/issuer-service-migration`](../../../extensions/issuer-service/issuer-service-migration/README.md) | this launcher | Migration set: `V20260801.4` (0.14.0 baseline: `holders`, `attestation_definitions`, `credential_definitions`, `edc_lease`, `edc_issuance_process`, `edc_jti_validation`), `V20260801.5` (`membership_attestation`, `domain_attestation`), `V20260805.2` (0.15 delta on `holders`, `edc_issuance_process`) |
| [`extensions/identity-hub/identity-hub-migration`](../../../extensions/identity-hub/identity-hub-migration/README.md) | this launcher | Migration set for tables shared with the identity-hub |
| [`spi/issuer-service-spi`](../../../spi/issuer-service-spi/README.md), `spi/migration-spi` | transitive | Attestation and migration contracts |

### Upstream EDC artifacts (version `0.15.0`)

Declared in the launcher and base; each pulls many more (145 `org.eclipse.edc` artifacts on the resolved classpath).

| Dependency | Role |
|------------|------|
| `libs.edc.issuerservice.bom` (`issuerservice-bom`) | Issuer service runtime: issuance, holders, credential and attestation definitions, DCP issuer API, STS, DID, status list. The base excludes `issuer-admin-api-authentication` and `identityhub-api-authorization`, so the admin API runs without those two modules |
| `libs.edc.issuerservice.bom.sql` (`issuerservice-feature-sql-bom`) | SQL stores for holders, credential definitions, attestation definitions, issuance process, credentials, DID, key pairs, participant context, STS clients, JTI |
| `libs.edc.issuerservice.db.attestations` (`issuerservice-database-attestations`) | Database attestation source used by attestation definitions |
| `libs.edc.ext.vault.hashicorp` (`vault-hashicorp`) | HashiCorp Vault |
| `libs.bundles.connector` | `boot`, `connector-core`, observability API, JDK logger, `configuration-filesystem`, `micrometer-core`, `transaction-local`, `http`, `token-core`, `runtime-core` |

## Configuration

Source for upstream settings: the `0.15.0` sources of the named artifact. Settings that are required or have no
default are marked. Repository defaults and deployed values (Helm, compose) are not in this repository.

### Web contexts

| Property | Default | Description | Source file |
|----------|---------|-------------|-------------|
| `WEB_HTTP_PORT` | `8080` | Default context (port) | `Dockerfile` |
| `WEB_HTTP_PATH` | `/api` | Default context (path) | `Dockerfile` |
| `WEB_HTTP_ISSUERADMIN_PORT` | `8181` | Issuer admin API (attestation endpoints); upstream default `15152` (port) | `Dockerfile`; `issuer-admin-api-configuration`: `IssuerAdminApiConfigurationExtension` |
| `WEB_HTTP_ISSUERADMIN_PATH` | `/api/issueradmin` | Issuer admin API (attestation endpoints); upstream default `/api/issuer` (path) | `Dockerfile`; `issuer-admin-api-configuration`: `IssuerAdminApiConfigurationExtension` |
| `WEB_HTTP_ISSUANCE_PORT` | `8282` | DCP issuance API; upstream default `13132` (port) | `Dockerfile`; `dcp-issuer-api`: `IssuerApiExtension` |
| `WEB_HTTP_ISSUANCE_PATH` | `/api/issuance` | DCP issuance API; upstream default `/api/issuance` (path) | `Dockerfile`; `dcp-issuer-api`: `IssuerApiExtension` |
| `WEB_HTTP_ATTESTATION_PORT` | `8383` | Context `attestation` (port); no effect: no module registers a context named `attestation` and EDC opens only registered contexts (`JettyExtension` registers only `default`); the attestation endpoints are on `issueradmin` | `Dockerfile` |
| `WEB_HTTP_ATTESTATION_PATH` | `/api/attestation` | Context `attestation` (path); no effect: no module registers a context named `attestation` and EDC opens only registered contexts (`JettyExtension` registers only `default`); the attestation endpoints are on `issueradmin` | `Dockerfile` |
| `WEB_HTTP_STS_PORT` | `8484` | Secure token service; upstream default `9292` (port) | `Dockerfile`; `sts-api`: `StsApiConfigurationExtension` |
| `WEB_HTTP_STS_PATH` | `/api/sts` | Secure token service; upstream default `/api/sts` (path) | `Dockerfile`; `sts-api`: `StsApiConfigurationExtension` |
| `WEB_HTTP_STATUSLIST_PORT` | `9999` | Status list. (port) | `Dockerfile` |
| `WEB_HTTP_STATUSLIST_PATH` | `/api/statuslist` | Status list. (path) | `Dockerfile` |

The `WEB_HTTP_*` variables map to the `web.http.<context>.port` and `.path` properties (EDC environment variable
convention). Contexts `identity` (`15151`, `/api/identity`) and `did` (`10100`, `/`; constant
`IdentityHubApiContext.IH_DID`, keys `web.http.did.port` and `web.http.did.path`) are also defined upstream by
`identity-api-configuration` and `local-did-publisher`, with no override in the `Dockerfile`.

### Repository modules

| Property | Default | Description | Source file |
|----------|---------|-------------|-------------|
| `authorized.domain.issuance` | none | Single domain this issuer may attest | `extensions/issuer-service/domain-attestation-api/src/main/java/org/eclipse/edc/issuerservice/DomainIssuerServiceCoreExtension.java` |
| `edc.sql.store.domain.datasource` | `default` | Datasource of the domain attestation store | `extensions/issuer-service/domain-attestation-store-sql/src/main/java/org/eclipse/dse/issuerservice/store/sql/SqlDomainAttestationStoreExtension.java` |
| `edc.sql.store.membership.datasource` | `default` | Datasource of the membership attestation store | `extensions/issuer-service/membership-attestation-store-sql/src/main/java/org/eclipse/dse/issuerservice/store/sql/SqlMembershipAttestationStoreExtension.java` |
| `edc.migration.datasource.issuerservice` | `default` | Datasource of the issuer-service migrations | `extensions/issuer-service/issuer-service-migration/src/main/java/org/eclipse/dse/migration/issuerservice/IssuerServiceMigrationExtension.java` |
| `edc.migration.datasource.identityhub` | `default` | Datasource of the identity-hub migrations | `extensions/identity-hub/identity-hub-migration/src/main/java/org/eclipse/dse/migration/identityhub/IdentityHubMigrationExtension.java` |
| `edc.migration.datasource.shared` | `default` | Datasource of the shared migrations | `extensions/common/migration/migration-shared/src/main/java/org/eclipse/dse/migration/shared/SharedMigrationExtension.java` |
| `edc.migration.enabled` | `true` | Turns boot-time migrations off (debugging only) | `extensions/common/migration/flyway-core/src/main/java/org/eclipse/dse/migration/flyway/FlywayMigrationExtension.java` |
| `edc.migration.lock.retry.count` | `50` | Flyway lock retries | same |
| `edc.migration.barrier.expected-modules` | none | Runtimes to wait for before migrating a shared database | same |
| `edc.migration.barrier.timeout-seconds` | `120` | Barrier wait | same |
| `edc.participant.id` | `anonymous` in the seed extension (`ServiceExtensionContext.ANONYMOUS_PARTICIPANT`); none in flyway-core | Participant id; also the `participantContextId` migration placeholder | `extensions/common/participant-context-single-vault-seed/src/main/java/org/eclipse/dse/common/participantcontext/SingleParticipantContextVaultSeedExtension.java`, `FlywayMigrationExtension.java` |
| `edc.participant.context.id` | none | Participant context id | `SingleParticipantContextVaultSeedExtension.java` |
| `edc.vault.hashicorp.url` | none | Vault URL, read to seed the per-participant vault config | `SingleParticipantContextVaultSeedExtension.java` |
| `edc.vault.hashicorp.token` | none | Vault token, read to seed the per-participant vault config | `SingleParticipantContextVaultSeedExtension.java` |
| `edc.vault.hashicorp.folder` | none | Vault folder, read to seed the per-participant vault config | `SingleParticipantContextVaultSeedExtension.java` |

`vc-revocation-patch` defines no `@Setting`.

### Upstream: datasources and SQL

| Property | Default | Description | Source file |
|----------|---------|-------------|-------------|
| `edc.datasource.<name>.*` | `url` required | Per-datasource JDBC `url`, `password` and user, pool sizes and pool tests (suffix names other than `url`, `password`) | `sql-pool-apache-commons`: `CommonsConnectionPoolServiceExtension` |
| `edc.sql.schema.autocreate` | `false` | Create store schemas at boot; `false`, Flyway owns tables | `sql-bootstrapper`: `SqlSchemaBootstrapperExtension` |
| `edc.sql.fetch.size` | `5000` | SQL fetch size | `sql-core`: `SqlCoreExtension` |
| `edc.sql.store.holder.datasource` | `default` | Holder store | `issuerservice-holder-store-sql`: `SqlHolderStoreExtension` |
| `edc.sql.store.credentialdefinitions.datasource` | `default` | Credential definition store | `issuerservice-credential-definition-store-sql` |
| `edc.sql.store.attestationdefinitions.datasource` | `default` | Attestation definition store | `issuerservice-attestation-definition-store-sql` |
| `edc.sql.store.issuanceprocess.datasource` | `default` | Issuance process store | `issuance-process-store-sql` |
| `edc.sql.store.credentials.datasource` | `default` | Credential store | `identity-hub-credentials-store-sql` |
| `edc.sql.store.didresource.datasource` | `default` | DID resource store | `identity-hub-did-store-sql` |
| `edc.sql.store.keypair.datasource` | `default` | Key pair store | `identity-hub-keypair-store-sql` |
| `edc.sql.store.participantcontext.datasource` | `default` | Participant context store | `identity-hub-participantcontext-store-sql` |
| `edc.sql.store.stsclient.datasource` | `default` | STS client store | `sts-client-store-sql` |
| `edc.sql.store.jti.datasource` | `default` | JTI validation store | `jti-validation-store-sql` |

### Upstream: vault

| Property | Default | Description | Source file |
|----------|---------|-------------|-------------|
| `edc.vault.hashicorp.url` | required | Vault URL | `vault-hashicorp`: `HashicorpVaultConfig` |
| `edc.vault.hashicorp.token` | none | Token (default token authentication) | same |
| `edc.vault.hashicorp.clientid` | none | OAuth2 client id for Vault access | same |
| `edc.vault.hashicorp.clientsecret` | none | OAuth2 client secret for Vault access | same |
| `edc.vault.hashicorp.tokenurl` | none | OAuth2 token endpoint URL | same |
| `edc.vault.hashicorp.folder` | none | Secret folder | same |
| `edc.vault.hashicorp.api.secret.path` | `/v1/secret` | Secret API path | same |
| `edc.vault.hashicorp.api.health.check.path` | `/v1/sys/health` | Health path | same |
| `edc.vault.hashicorp.health.check.enabled` | `true` | Vault health check | same |
| `edc.vault.hashicorp.health.check.standby.ok` | `false` | Standby counts as healthy | same |
| `edc.vault.hashicorp.token.scheduled-renew-enabled` | `true` | Automatic token renewal | same |
| `edc.vault.hashicorp.token.ttl` | `300` | Token TTL in seconds | same |
| `edc.vault.hashicorp.token.renew-buffer` | `30` | Renew buffer in seconds | same |
| `edc.vault.hashicorp.allow-fallback` | `true` | Fall back to the default partition | same |

### Upstream: issuance, credentials and identity

| Property | Default | Description | Source file |
|----------|---------|-------------|-------------|
| `edc.issuance.anonymous.allowed` | `false` | Allow anonymous onboarding | `dcp-issuer-core`: `DcpIssuerCoreExtension` |
| `edc.iam.accesstoken.jti.validation` | `false` | Access tokens usable once | `dcp-issuer-core`: `DcpIssuerCoreExtension`; `common-core`: `DefaultServicesExtension` |
| `edc.issuer.statuslist.signing.key.alias` | required | Vault alias of the key signing status list credentials | `issuerservice-credentials`: `CredentialServiceExtension` |
| `edc.statuslist.callback.address` | derived when unset: `http://<edc.hostname>:<web.http.statuslist.port><web.http.statuslist.path>` (upstream defaults `9999`, `/statuslist`) | Status list endpoint address | `local-statuslist-publisher`: `LocalStatusListCredentialPublisherExtension` |
| `edc.iam.credential.revocation.cache.validity` | `900000` ms | Cache of status list credentials | `common-core`: `DefaultServicesExtension` |
| `edc.iam.credential.revocation.mimetype` | `*` | Accepted revocation list content types | same |
| `edc.iam.sts.token.expiration` | `5` min | Self-issued ID token expiry | `sts-core`: `EmbeddedStsServiceExtension` |
| `edc.did.resolver.cache.expiry` | `300000` ms | DID document cache | `identity-did-core`: `IdentityDidCoreExtension` |
| `edc.webdid.doh.url` | none | DNS-over-HTTPS resolver for did:web | `identity-did-web`: `WebDidExtension` |
| `edc.iam.did.web.use.https` | `true` | `https` scheme for did:web URLs | same |
| `edc.issuer.issuance.state-machine.iteration-wait-millis` | `1000` | Issuance state machine wait | `state-machine-lib`: `StateMachineConfiguration`; prefix from `issuerservice-issuance`: `IssuanceCoreExtension` (`@SettingContext("edc.issuer.issuance")`) |
| `edc.issuer.issuance.state-machine.batch-size` | `20` | Entities per iteration | same |
| `edc.issuer.issuance.send.retry.limit` | `7` | Retries before failure | same |
| `edc.issuer.issuance.send.retry.base-delay.ms` | `1000` | Retry base delay | same |

### Upstream: runtime, web and observability

| Property | Default | Description | Source file |
|----------|---------|-------------|-------------|
| `edc.hostname` | `localhost` | Runtime hostname | `runtime-core`: `RuntimeCoreServicesExtension` |
| `edc.runtime.id` | random UUID | Runtime id | `boot`: `BootServicesExtension` |
| `edc.component.id` | random UUID | Component id | `boot`: `BootServicesExtension` |
| `edc.fs.config` | none | Path of a properties file loaded as configuration | `configuration-filesystem`: `FsConfigurationExtension` |
| `edc.http.client.https.enforce` | `false` | Enforce HTTPS on the HTTP client | `runtime-core`: `OkHttpClientConfiguration` |
| `edc.http.client.timeout.connect` | `30` s | HTTP client connect timeout | same |
| `edc.http.client.timeout.read` | `30` s | HTTP client read timeout | same |
| `edc.http.client.send.buffer.size` | `0` | HTTP client send buffer, bytes | same |
| `edc.http.client.receive.buffer.size` | `0` | HTTP client receive buffer, bytes | same |
| `edc.core.retry.retries.max` | `5` | Retry policy max retries | `runtime-core`: `RetryPolicyConfiguration` |
| `edc.core.retry.backoff.min` | `500` ms | Exponential backoff minimum | same |
| `edc.core.retry.backoff.max` | `10000` ms | Exponential backoff maximum | same |
| `edc.core.retry.log.on.retry` | `false` | Log the retry retry event | same |
| `edc.core.retry.log.on.retry.scheduled` | `false` | Log the retry.scheduled retry event | same |
| `edc.core.retry.log.on.retries.exceeded` | `false` | Log the retries.exceeded retry event | same |
| `edc.core.retry.log.on.failed.attempt` | `false` | Log the failed.attempt retry event | same |
| `edc.core.retry.log.on.abort` | `false` | Log the abort retry event | same |
| `edc.jsonld.http.enabled` | `false` | Resolve remote JSON-LD documents over http | `json-ld`: `JsonLdExtension` |
| `edc.jsonld.https.enabled` | `false` | Resolve remote JSON-LD documents over https | `json-ld`: `JsonLdExtension` |
| `edc.jsonld.vocab.disable` | `false` | Disable the `@vocab` context | same |
| `edc.jsonld.prefixes.check` | `true` | Validate expanded objects against prefixes | same |
| `edc.web.https.keystore.path` | none | HTTPS keystore path | `jetty-core`: `JettyExtension`, `JettyConfiguration` |
| `edc.web.https.keystore.type` | `PKCS12` | HTTPS keystore type | `jetty-core`: `JettyExtension`, `JettyConfiguration` |
| `edc.web.https.keystore.password` | `password` | HTTPS keystore password | `jetty-core`: `JettyExtension`, `JettyConfiguration` |
| `edc.web.https.keymanager.password` | `password` | HTTPS key manager password | `jetty-core`: `JettyExtension`, `JettyConfiguration` |
| `edc.web.rest.cors.enabled` | `false` | CORS switch | `jersey-core`: `JerseyExtension` |
| `edc.web.rest.cors.origins` | `*` | CORS allowed origins | `jersey-core`: `JerseyExtension` |
| `edc.web.rest.cors.headers` | see source | CORS allowed headers | `jersey-core`: `JerseyExtension` |
| `edc.web.rest.cors.methods` | see source | CORS allowed methods | `jersey-core`: `JerseyExtension` |
| `edc.metrics.enabled` | `true` | Metrics switch | `micrometer-core`: `MicrometerExtension` |
| `edc.metrics.system.enabled` | `true` | System metrics | `micrometer-core`: `MicrometerExtension` |
| `edc.metrics.okhttp.enabled` | `true` | OkHttp metrics | `micrometer-core`: `MicrometerExtension` |
| `edc.metrics.executor.enabled` | `true` | Executor metrics | `micrometer-core`: `MicrometerExtension` |

## Tests

No tests.

## References

- Domain README: [issuer-service](../../../extensions/issuer-service/README.md)
- Migrations: [issuer-service-migration](../../../extensions/issuer-service/issuer-service-migration/README.md)
