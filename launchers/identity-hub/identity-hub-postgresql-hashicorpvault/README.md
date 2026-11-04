# Identity Hub PostgreSQL HashiCorp Vault

## Purpose

Final runtime of the identity hub: shadow jar and Docker image backed by PostgreSQL and HashiCorp Vault. This page lists
what the runtime contains and every setting those modules read.

## Usage

`build.gradle.kts` (plugins `application`, `shadow`; main class `org.eclipse.edc.boot.system.runtime.BaseRuntime`; jar
`identity-hub-postgresql-hashicorpvault.jar`; image from `Dockerfile`: Temurin 21 JRE on Alpine, non-root `appuser`,
uid 1000, OpenTelemetry javaagent, `HEALTHCHECK NONE`). Versions below:
EDC `0.15.0` (`gradle/libs.versions.toml`); upstream sources read in the IdentityHub and Connector repositories at tag
`v0.15.0`.

### Modules of this repository on the runtime classpath

| Module | Brought by | Role |
|--------|-----------|------|
| [`launchers/identity-hub/identity-hub-base`](../identity-hub-base/README.md) | this launcher | Base runtime, see below |
| [`extensions/identity-hub/did-web-parser`](../../../extensions/identity-hub/did-web-parser/README.md) | base | Any `did:web` resolves to `edc.participant.id` |
| [`extensions/identity-hub/identity-hub-iatp`](../../../extensions/identity-hub/identity-hub-iatp/README.md) | base | Scope to credential criterion mapping |
| [`extensions/identity-hub/superuser-seed`](../../../extensions/identity-hub/superuser-seed/README.md) | base | Seeds the super-user participant context and its vault config |
| [`extensions/identity-hub/participant-activation-healer`](../../../extensions/identity-hub/participant-activation-healer/README.md) | base | Re-activates a context stuck in `CREATED` |
| [`extensions/common/vc-revocation-patch`](../../../extensions/common/vc-revocation-patch/README.md) | base | Disables revocation checks |
| [`extensions/common/metrics/custom-micrometer`](../../../extensions/common/metrics/custom-micrometer/README.md) | base | Micrometer SLO buckets |
| [`extensions/common/migration/flyway-core`](../../../extensions/common/migration/flyway-core/README.md) | this launcher | Flyway engine |
| [`extensions/common/migration/migration-shared`](../../../extensions/common/migration/migration-shared/README.md) | this launcher | Migration set for `edc_lease` |
| [`extensions/identity-hub/identity-hub-migration`](../../../extensions/identity-hub/identity-hub-migration/README.md) | this launcher | Migration set for the identity-hub tables |
| `spi/common-spi`, `spi/migration-spi` | transitive | Shared constants and migration contracts |

### Upstream EDC artifacts (version `0.15.0`)

Declared in the launcher and the base.

| Dependency | Brought by | Role |
|------------|-----------|------|
| `libs.edc.identityhub.bom` (`identityhub-bom`) | base | Identity hub runtime: `identityhub-base-bom` (common core, DID, participants, key pairs, local DID publisher, credential offer handler, DCP core and presentation, storage and credential-offer APIs, credential watchdog, STS account provisioner, DID, participant-context, verifiable-credentials and key-pair APIs, identity API configuration) plus the embedded STS (`sts-account-service-local`, `sts-core`, `sts-api`). The base excludes `identityhub-api-authentication` and `identityhub-api-authorization`, so the APIs run without those two modules |
| `libs.edc.identityhub.local.statuslist.publisher` (`local-statuslist-publisher`) | base | Publishes status list credentials locally |
| `libs.edc.participant.context.config.core` (`participant-context-config-core`) | base | Writable in-memory participant-context config store |
| `libs.bundles.connector` | base | `boot`, `connector-core`, observability API, JDK logger, `configuration-filesystem`, `micrometer-core`, `transaction-local`, `http`, `token-core`, `runtime-core` |
| `libs.edc.identityhub.sql.bom` (`identityhub-feature-sql-bom`) | this launcher | SQL stores: credentials, DID, key pair, participant context, holder credential request, holder credential offer, STS client; plus `sql-core`, `transaction-local`, `sql-pool`, `sql-bootstrapper`, JTI validation store, `sql-lease-core` and the PostgreSQL driver |
| `libs.edc.ext.vault.hashicorp` (`vault-hashicorp`) | this launcher | HashiCorp Vault |

## Configuration

Source for upstream settings: the `0.15.0` sources of the named artifact.

### Web contexts

The `WEB_HTTP_*` variables map to the `web.http.<context>.port` and `.path` properties (EDC environment variable
convention).

| Property | Default | Description | Source file |
|----------|---------|-------------|-------------|
| `WEB_HTTP_PORT` / `WEB_HTTP_PATH` | `8080` / `/api` | Default context | `Dockerfile` |
| `WEB_HTTP_IDENTITY_PORT` / `_PATH` | `8181` / `/api/identity` | Identity API; upstream default `15151` / `/api/identity` | `Dockerfile`; `identity-api-configuration`: `IdentityApiConfigurationExtension` |
| `WEB_HTTP_CREDENTIALS_PORT` / `_PATH` | `8282` / `/api/credentials` | Credentials API (DCP presentation and storage); upstream default `13131` / `/api/credentials` | `Dockerfile`; `credentials-api-configuration`: `CredentialsApiConfigurationExtension` |
| `WEB_HTTP_DID_PORT` / `_PATH` | `8383` / `/api/did` | DID endpoint (context `did`); upstream default `10100` / `/` | `Dockerfile`; `local-did-publisher`: `LocalDidPublisherExtension` |
| `WEB_HTTP_STS_PORT` / `_PATH` | `8484` / `/api/sts` | STS API; upstream default `9292` / `/api/sts` | `Dockerfile`; `sts-api`: `StsApiConfigurationExtension` |
| `web.http.statuslist.port` / `.path` | upstream `9999` / `/statuslist` (no override in the `Dockerfile`) | Status list credential endpoint | `local-statuslist-publisher`: `LocalStatusListCredentialPublisherExtension` |

### Repository modules

| Property | Default | Description | Source file |
|----------|---------|-------------|-------------|
| `edc.participant.id` | `anonymous` (`ServiceExtensionContext.ANONYMOUS_PARTICIPANT`) | Participant id: returned for any `did:web`, id of the seeded context, key id prefix; also the `participantContextId` migration placeholder | `extensions/identity-hub/did-web-parser/src/main/java/org/eclipse/edc/dse/identityhub/DidWebParserExtension.java`, `extensions/identity-hub/superuser-seed/src/main/java/org/eclipse/dse/identityhub/seed/ParticipantContextSeedExtension.java` |
| `edc.ih.api.superuser.services` | `[]` | JSON list of super-user service endpoints | `ParticipantContextSeedExtension.java` |
| `edc.ih.api.superuser.force.recreate` | `false` | Delete and recreate the super-user context at startup | `ParticipantContextSeedExtension.java` |
| `edc.iam.sts.publickey.alias` | required | Vault alias of the STS public key | `ParticipantContextSeedExtension.java` |
| `edc.iam.sts.privatekey.alias` | required | Vault alias of the STS private key | `ParticipantContextSeedExtension.java` |
| `edc.vault.hashicorp.url` / `.token` / `.folder` | none | Also read by the seed to build the per-participant vault config | `ParticipantContextSeedExtension.java` |
| `edc.migration.datasource.identityhub` | `default` | Datasource of the identity-hub migrations | `extensions/identity-hub/identity-hub-migration/src/main/java/org/eclipse/dse/migration/identityhub/IdentityHubMigrationExtension.java` |
| `edc.migration.datasource.shared` | `default` | Datasource of the shared migrations | `extensions/common/migration/migration-shared/src/main/java/org/eclipse/dse/migration/shared/SharedMigrationExtension.java` |
| `edc.migration.enabled`, `edc.migration.lock.retry.count`, `edc.migration.barrier.expected-modules`, `edc.migration.barrier.timeout-seconds` | see [flyway-core](../../../extensions/common/migration/flyway-core/README.md) | Flyway engine and barrier | `extensions/common/migration/flyway-core/src/main/java/org/eclipse/dse/migration/flyway/FlywayMigrationExtension.java` |

`did-web-parser`, `identity-hub-iatp`, `participant-activation-healer` (retry delays are constants) and
`vc-revocation-patch` define no other `@Setting`.

### Upstream: datasources and SQL

| Property | Default | Description | Source file |
|----------|---------|-------------|-------------|
| `edc.datasource.<name>.*` | `url` required | Per-datasource JDBC `url`, `password` and user, pool sizes and pool tests | `sql-pool-apache-commons`: `CommonsConnectionPoolServiceExtension` |
| `edc.sql.schema.autocreate` | `false` | Create store schemas at boot; `false`, Flyway owns tables | `sql-bootstrapper`: `SqlSchemaBootstrapperExtension` |
| `edc.sql.fetch.size` | `5000` | SQL fetch size | `sql-core`: `SqlCoreExtension` |
| `edc.sql.store.credentials.datasource` | `default` | Credential store | `identity-hub-credentials-store-sql`: `SqlCredentialStoreExtension` |
| `edc.sql.store.didresource.datasource` | `default` | DID resource store | `identity-hub-did-store-sql`: `SqlDidResourceStoreExtension` |
| `edc.sql.store.keypair.datasource` | `default` | Key pair store | `identity-hub-keypair-store-sql`: `SqlKeyPairResourceStoreExtension` |
| `edc.sql.store.participantcontext.datasource` | `default` | Participant context store | `identity-hub-participantcontext-store-sql`: `SqlParticipantContextStoreExtension` |
| `edc.sql.store.stsclient.datasource` | `default` | STS client store | `sts-client-store-sql`: `SqlStsClientStoreExtension` |
| `edc.sql.store.credentialrequest.datasource` | `default` | Holder credential request store and, with the same key, the holder credential offer store | `holder-credential-request-store-sql`: `SqlHolderCredentialRequestStoreExtension`; `holder-credential-offer-store-sql`: `SqlCredentialOfferStoreExtension` |
| `edc.sql.store.jti.datasource` | `default` | JTI validation store | `jti-validation-store-sql` (Connector): `SqlJtiValidationStoreExtension` |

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

### Upstream: credentials, STS and identity

| Property | Default | Description | Source file |
|----------|---------|-------------|-------------|
| `edc.iam.accesstoken.jti.validation` | `false` | Access tokens usable once (replay guard) | `common-core`: `DefaultServicesExtension`; `dcp-identityhub-core`: `DcpHolderCoreExtension` |
| `edc.iam.credential.revocation.cache.validity` | `900000` ms | Validity of cached status list credential entries | `common-core`: `DefaultServicesExtension` |
| `edc.iam.credential.revocation.mimetype` | `*` | Accepted revocation list content types | same |
| `edc.iam.credential.status.check.period` | `60` s | Credential watchdog period; `<= 0` disables it | `credential-watchdog`: `CredentialWatchdogExtension` |
| `edc.iam.credential.status.check.delay` | none (optional); the source has a constant `DEFAULT_WATCHDOG_INITIAL_DELAY = 5` | Initial delay of the watchdog, in seconds | same |
| `edc.iam.credential.renewal.graceperiod` | `604800` s (one week) | Grace period before expiry at which renewal starts | same |
| `edc.iam.sts.token.expiration` | `5` min | Self-issued ID token expiry | `sts-core`: `EmbeddedStsServiceExtension` |
| `edc.statuslist.callback.address` | none | Status list endpoint address | `local-statuslist-publisher`: `LocalStatusListCredentialPublisherExtension` |
| `edc.did.resolver.cache.expiry` | `300000` ms | DID document cache | `identity-did-core`: `IdentityDidCoreExtension` |
| `edc.webdid.doh.url` | none | DNS-over-HTTPS resolver for did:web | `identity-did-web`: `WebDidExtension` |
| `edc.iam.did.web.use.https` | `true` | `https` scheme for did:web URLs | same |

### Upstream: runtime, web and observability

Generic EDC runtime settings (`edc.hostname`, `edc.runtime.id`, `edc.http.client.*`, `edc.core.retry.*`, `edc.jsonld.*`,
`edc.web.https.*`, `edc.web.rest.cors.*`, `edc.metrics.*`) come from the same `libs.bundles.connector` and are listed
with their sources in the
[issuer-service launcher README](../../issuer-service/issuer-service-postgresql-hashicorpvault/README.md#upstream-runtime-web-and-observability).

## Tests

No tests.

## References

- Domain README: [Identity Hub](../../../extensions/identity-hub/README.md)
- Base runtime: [identity-hub-base](../identity-hub-base/README.md)
- Same upstream settings for the issuer service: [issuer-service-postgresql-hashicorpvault](../../issuer-service/issuer-service-postgresql-hashicorpvault/README.md)
- Upstream: [eclipse-edc/IdentityHub](https://github.com/eclipse-edc/IdentityHub), tag `v0.15.0`
