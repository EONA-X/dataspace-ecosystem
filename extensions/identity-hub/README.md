# Identity Hub

## Purpose

The identity-hub domain customises the upstream Eclipse EDC IdentityHub ([eclipse-edc/IdentityHub](https://github.com/eclipse-edc/IdentityHub), a sibling repository, not part of this one) for the Eona-X dataspace. The IdentityHub stores a participant's verifiable credentials, publishes its DID document, runs the embedded STS and answers IATP presentation queries; this repository only adds small extensions around it (DID resolution, scope mapping, seeding, activation workaround, database migration) and packages the result as a runtime image. For the upstream behaviour, read the [upstream documentation](https://github.com/eclipse-edc/IdentityHub/tree/main/docs) rather than this page.

It is used by participant operators, who deploy one identity hub per participant.

## Architecture and modules

| Module | Role |
|--------|------|
| [`extensions/identity-hub/did-web-parser`](did-web-parser/README.md) | Replaces the upstream `DidWebParser`: any `did:web` is resolved to the local participant id (`edc.participant.id`). |
| [`extensions/identity-hub/identity-hub-iatp`](identity-hub-iatp/README.md) | Provides a `ScopeToCriterionTransformer` that maps Eona-X credential-type scopes to a credential query criterion. |
| [`extensions/identity-hub/identity-hub-migration`](identity-hub-migration/README.md) | Registers the Flyway migration set for the identity-hub database. |
| [`extensions/identity-hub/participant-activation-healer`](participant-activation-healer/README.md) | Re-activates a participant context left in `CREATED` state (workaround for an upstream race). |
| [`extensions/identity-hub/superuser-seed`](superuser-seed/README.md) | Seeds the super-user participant context (admin role, key, service endpoints, vault config) at startup. |
| `launchers/identity-hub` | Aggregator for the launchers below; applies `gradle/launcher-vault-dependencies.gradle.kts` (`launchers/identity-hub/build.gradle.kts`). |
| [`launchers/identity-hub/identity-hub-base`](../../launchers/identity-hub/identity-hub-base/README.md) | Runtime dependency set: the extensions above (except migration), `custom-micrometer`, `vc-revocation-patch`, the upstream IdentityHub BOM (without `identityhub-api-authentication` and `identityhub-api-authorization`) and a writable participant-context config store. |
| [`launchers/identity-hub/identity-hub-postgresql-hashicorpvault`](../../launchers/identity-hub/identity-hub-postgresql-hashicorpvault/README.md) | Deployable runtime: base + upstream SQL BOM + HashiCorp Vault + Flyway + `identity-hub-migration`; shadow jar and `Dockerfile`. |

Notes verified in code:

- `ParticipantContextSeedExtension` carries no `@Extension` annotation; it is loaded through its `META-INF/services` entry only.
- `IdentityHubIatpExtension` injects a `WebService` that it does not use.
- The migration extension is also used by the issuer-service launcher (see [issuer-service-migration](../issuer-service/issuer-service-migration/README.md)).

## Configuration

Properties live in the module READMEs, not here:

| Area | Where |
|------|-------|
| Participant id, super-user seed, STS key aliases, vault config | [superuser-seed](superuser-seed/README.md), [did-web-parser](did-web-parser/README.md) |
| Identity-hub migration datasource | [identity-hub-migration](identity-hub-migration/README.md) |
| Web contexts (`WEB_HTTP_*`) | [identity-hub-postgresql-hashicorpvault](../../launchers/identity-hub/identity-hub-postgresql-hashicorpvault/README.md) |
| Datasources and vault settings of the upstream SQL and HashiCorp Vault modules, other upstream settings | [identity-hub-postgresql-hashicorpvault](../../launchers/identity-hub/identity-hub-postgresql-hashicorpvault/README.md) |

## Main flows

### Participant activation and the activation healer

At startup the [superuser-seed](superuser-seed/README.md) creates (or, on restart, only re-seeds the vault config of) the super-user participant context. The [participant-activation-healer](participant-activation-healer/README.md) then re-activates a context left in `CREATED` state, with delays of 3, 8, 20 and 45 s between checks (about 76 s in total).

Why (still true in 0.18.1): the upstream IdentityHub 0.15.x adds the key pair before activation, and DID publication on `KeyPairAdded` fails while the context is `CREATED` (see the [EDC 0.15 upgrade guide](../../docs/devlog/2026-09-11-edc-0.15-upgrade-guide.md)). Upstream, `DidDocumentServiceImpl.publish` refuses to publish unless the context state is `ACTIVATED` (`Cannot publish DID ... because the ParticipantContext state is not 'ACTIVATED'`).

### IATP credential presentation (scope mapping only)

Presentation itself is upstream IdentityHub behaviour (see the upstream documentation). The only custom step in this repository is the scope mapping of [identity-hub-iatp](identity-hub-iatp/README.md): a scope `org.eclipse.dse.vc.type:<credentialType>:read` becomes the criterion `verifiableCredential.credential.type contains <credentialType>`.

## Operations

- Image: built from `launchers/identity-hub/identity-hub-postgresql-hashicorpvault/Dockerfile` (Temurin 21 JRE alpine, non-root user `appuser` uid 1000, OpenTelemetry javaagent, `HEALTHCHECK NONE`). The main class is `org.eclipse.edc.boot.system.runtime.BaseRuntime`.
- Migrations: Flyway scripts under `db/migration/identity-hub` run through `identity-hub-migration`; see its [README](identity-hub-migration/README.md) and the [Flyway core README](../common/migration/flyway-core/README.md).
- Restart behaviour: the participant-context config store is SQL-backed since EDC 0.17; the vault config is still upserted at each start (database created before 0.17, changed vault URL or token).
- Troubleshooting: a participant stuck in `CREATED` after about 76 s is logged as severe by the healer; the seed fails with `EdcException` when the STS public key is missing from the vault.

## References

- Module READMEs: see the table in Architecture and modules
- [Issuer service migration README](../issuer-service/issuer-service-migration/README.md)
- [Flyway core README](../common/migration/flyway-core/README.md)
- [Credentials documentation](../../docs/credentials/README.md)
- [EDC 0.15 upgrade guide](../../docs/devlog/2026-09-11-edc-0.15-upgrade-guide.md)
- [Documentation layout rules](../../docs/README.md)
- Upstream: [eclipse-edc/IdentityHub](https://github.com/eclipse-edc/IdentityHub)
