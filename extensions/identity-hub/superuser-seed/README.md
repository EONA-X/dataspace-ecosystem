# Superuser Seed

## Purpose

Seeds the super-user participant context of the identity hub at startup: admin scope, key, service endpoints and vault
config.

## Usage

`ParticipantContextSeedExtension` (extension name `Root User Seeding`) carries no `@Extension` annotation; it is loaded
through its `META-INF/services` entry only. It injects `ParticipantContextService`, `ParticipantContextConfigService`,
`Vault`, `TypeManager` and `Monitor`. It is on the runtime classpath through
[`identity-hub-base`](../../../launchers/identity-hub/identity-hub-base/README.md), which also brings a writable
participant-context config store.

## Configuration

All properties are declared in
`src/main/java/org/eclipse/dse/identityhub/seed/ParticipantContextSeedExtension.java`.

| Property | Default | Description | Source file |
|----------|---------|-------------|-------------|
| `edc.participant.id` | anonymous participant (`ServiceExtensionContext.ANONYMOUS_PARTICIPANT`) | Participant id of the seeded context and prefix of the key id (`<id>#my-key`). Read with `context.getSetting`, no `@Setting`. | `ParticipantContextSeedExtension.java` |
| `edc.ih.api.superuser.services` | `[]` | JSON list of service endpoints defined for the super-user. | `ParticipantContextSeedExtension.java` |
| `edc.iam.sts.publickey.alias` | none (required) | Vault alias of the STS public key (PEM). Startup fails with `EdcException` if absent from the vault on first seed. | `ParticipantContextSeedExtension.java` |
| `edc.iam.sts.privatekey.alias` | none (required) | Vault alias of the STS private key. | `ParticipantContextSeedExtension.java` |
| `edc.ih.api.superuser.force.recreate` | `false` | Delete and recreate the super-user participant context at startup. | `ParticipantContextSeedExtension.java` |
| `edc.vault.hashicorp.url` | none (optional) | Vault URL, reused to seed the participant's own per-participant vault config. | `ParticipantContextSeedExtension.java` |
| `edc.vault.hashicorp.token` | none (optional) | Vault token, same use. | `ParticipantContextSeedExtension.java` |
| `edc.vault.hashicorp.folder` | none (optional) | Vault folder, stored as `folderPath` in the vault config when set. | `ParticipantContextSeedExtension.java` |

The vault-config JSON written by the seed hard-codes `secretPath=/v1/secret`, `healthCheckPath=/v1/sys/health`,
`ttl=300` and `renewBuffer=30`. It is built only when both `edc.vault.hashicorp.url` and `edc.vault.hashicorp.token`
are set; otherwise no vault config is seeded, neither on creation nor on re-seed. `folderPath` is added only when
`edc.vault.hashicorp.folder` is not blank.

## Behavior

1. `start()` optionally deletes the super-user context (`edc.ih.api.superuser.force.recreate`). A failed delete throws
   `EdcException`, including when the context does not exist yet (upstream `deleteParticipantContext` returns not-found).
2. If the participant context already exists, only its per-participant vault config (`edc.vault.hashicorp.config`) is
   re-seeded (upsert in the SQL config store). Since EDC 0.17 the store is persistent, so this no longer refills a wiped
   store; it creates the row for a database that predates it and follows a change of the vault URL, token or folder.
   Kept in 0.18.1 (eona-x/backlog#1470).
3. Otherwise the seed reads the STS public key from the vault and creates an active participant context with scope
   `identity-api:admin` (`IdentityApiScopes.ADMIN`, EDC 0.18; roles before), key id `<participantId>#my-key`, the
   configured service endpoints and the vault config. A context that already exists is not updated (step 2): one
   created before 0.18 keeps what it was created with.
4. If the creation fails, the seed throws.

The context may stay in `CREATED` state after step 3; see the
[participant activation healer](../participant-activation-healer/README.md).

## Tests

`ParticipantContextSeedExtensionTest` (`src/test/java/org/eclipse/dse/identityhub/seed/`). Run:
`./gradlew :extensions:identity-hub:superuser-seed:test`.

## References

- Domain README: [Identity Hub](../README.md)
- [Participant activation healer](../participant-activation-healer/README.md)
