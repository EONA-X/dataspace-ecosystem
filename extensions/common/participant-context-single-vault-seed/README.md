# Single Participant Context Vault Seed

## Purpose

Provides the participant context services of a single-participant runtime (a runtime that never
creates a participant context itself) and seeds the runtime's own HashiCorp Vault configuration into the private entries of its participant
context.

It replaces the upstream `SingleParticipantContextDefaultServicesExtension` (module
`participant-context-single-core`, excluded from the runtime dependencies). The upstream config store only
fills the public `entries()`, while `ParticipantContextConfig.getSensitiveString` reads only
`privateEntries()`. A single-participant runtime could therefore never resolve its own per-participant
vault configuration. This extension provides the same three services and also fills `privateEntries()`.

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

## Tests

`src/test/java/org/eclipse/dse/common/participantcontext/SingleParticipantContextVaultSeedExtensionTest.java`.
Run with `./gradlew :extensions:common:participant-context-single-vault-seed:test`.

## References

- Domain README: [common](../README.md).
