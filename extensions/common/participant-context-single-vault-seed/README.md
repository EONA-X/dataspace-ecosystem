# Single Participant Context Vault Seed

## Purpose

Provides the participant context services of a single-participant runtime (a runtime that never
creates a participant context itself) and seeds the runtime's own HashiCorp Vault configuration into the private entries of its participant
context.

It replaces the upstream `ClassicParticipantContextDefaultServicesExtension` (module
`participant-context-connector-classic-core` since EDC 0.18, `participant-context-single-core` before). The upstream config store only fills the public
`entries()`, while `ParticipantContextConfig.getSensitiveString` reads only `privateEntries()`. A single-participant runtime could therefore
never resolve its own per-participant vault configuration. This extension provides the same three services and also
fills `privateEntries()`. Still the case in 0.18.1 (checked at tag `v0.18.1`, eona-x/backlog#1470).

The launchers exclude the pre-0.18 module name, so on 0.18 the upstream extension is in fact still active next to this one
(see the upgrade guide, category 6).

## Usage

Extension: `org.eclipse.dse.common.participantcontext.SingleParticipantContextVaultSeedExtension`
("Single Participant Context Vault Seed Extension"). It provides:

| Service | Behavior |
|---------|----------|
| `SingleParticipantContextSupplier` (default) | Returns a `ParticipantContext` with the context id and `edc.participant.id` as identity. |
| `ParticipantContextConfigStore` | Read-only store holding one configuration: all runtime config entries as public entries, plus the vault config as private entry `edc.vault.hashicorp.config`. `save` throws `UnsupportedOperationException`. `get` returns `null` for any other context id. |
| `ParticipantIdentityResolver` (default) | Returns `edc.participant.id` for any protocol. |

The context id is `edc.participant.context.id` when set, otherwise `edc.participant.id`.

The vault config is built only when both `edc.vault.hashicorp.url` and `edc.vault.hashicorp.token` are
set. It uses fixed values: `secretPath` `/v1/secret`, `healthCheckPath` `/v1/sys/health`, `ttl` 300,
`renewBuffer` 30. `folderPath` is added when `edc.vault.hashicorp.folder` is not blank; without it the
per-participant client reads secrets at the KV root.

Used as `runtimeOnly` by these launcher bases: `control-plane-base`, `data-plane-base`,
`issuer-service-base`, `telemetry-agent-base`, `telemetry-service-base`, `telemetry-storage-base`,
`telemetry-csv-manager-base`, `federated-catalog-base` and `federated-catalog-filter-base`. The
identity-hub does not use it: it creates its participant through
`ParticipantContextService.createParticipantContext()`, which calls `save()` on this read-only store
(see `launchers/identity-hub/identity-hub-base/build.gradle.kts`).

## Configuration

| Property | Default | Description | Source file |
|----------|---------|-------------|-------------|
| `edc.participant.id` | `ANONYMOUS_PARTICIPANT` | Participant id of the runtime. | `src/main/java/org/eclipse/dse/common/participantcontext/SingleParticipantContextVaultSeedExtension.java` |
| `edc.participant.context.id` | none (optional) | Participant context id. Falls back to `edc.participant.id`. | same |
| `edc.vault.hashicorp.url` | none (optional) | Vault URL, reused for the per-participant vault config. | same |
| `edc.vault.hashicorp.token` | none (optional) | Vault token, same use. | same |
| `edc.vault.hashicorp.folder` | none (optional) | Vault folder path, same use. | same |

## EDC 0.16 and 0.17: `edc.encryption.strict`

The private entry `edc.vault.hashicorp.config` is stored unencrypted. EDC 0.16 and 0.17 read sensitive participant
config through an `EncryptionAlgorithmRegistry` whose default algorithm is `aes`; no AES module is on the classpaths and
`edc.encryption.strict` defaults to `true`, so reading the entry fails with
`Failed to decrypt sensitive config value for key edc.vault.hashicorp.config` (HTTP 500 on a management catalog request,
an empty cache with no error for the federated catalog crawler). A runtime that uses this extension on EDC 0.16 or 0.17
must set `edc.encryption.strict=false`. The key does not exist in 0.15 and is not needed on 0.18.1.

The federated catalog of the authority stays on 0.16 during the 0.18 migration: the `federatedcatalog` chart 0.1.4
sets the key by default (dataspace-charts). Details: `docs/devlog/2026-11-13-edc-0.16-upgrade-guide.md`.

## Tests

`src/test/java/org/eclipse/dse/common/participantcontext/SingleParticipantContextVaultSeedExtensionTest.java`.
Run with `./gradlew :extensions:common:participant-context-single-vault-seed:test`.

## References

- Domain README: [common](../README.md).
