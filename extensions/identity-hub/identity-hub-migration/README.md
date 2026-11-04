# Identity Hub Migration

## Purpose

Flyway migrations for the identity-hub store tables. Registered with the `MigrationRegistry` provided by
[`flyway-core`](../../common/migration/flyway-core/README.md), which explains how the sets are applied and why the
migrations are written the way they are.

## Usage

`IdentityHubMigrationExtension` (extension name `Identity Hub Database Migration`, categories `sql`, `persistence`,
`storage`) injects `MigrationRegistry` and registers one `MigrationSet` on the location
`classpath:db/migration/identity-hub`. Scripts: `V20260801.3__baseline_edc_0_14_0.sql` and
`V20260805.1__edc_0_15_identity_hub.sql`.

The set is wired into two runtimes, the identity-hub launcher
([identity-hub-postgresql-hashicorpvault](../../../launchers/identity-hub/identity-hub-postgresql-hashicorpvault/README.md))
and the issuer-service launcher. Five upstream store modules sit in both SQL BOMs:

```
identity-hub-credentials-store-sql      -> credential_resource
identity-hub-did-store-sql              -> did_resources
identity-hub-keypair-store-sql          -> keypair_resource
identity-hub-participantcontext-store-sql -> participant_context
sts-client-store-sql                    -> edc_sts_client
```

Both runtimes therefore create those tables, in the same database, and either may boot first. Wiring the set into only
one of them would make the migration depend on boot order.

The baseline `V20260801.3__baseline_edc_0_14_0.sql` also creates `edc_credential_offers` and
`edc_holder_credentialrequest` (`CREATE TABLE IF NOT EXISTS`), so both tables exist in every database the set runs on,
the issuer-service one included. Only the 0.15 delta `V20260805.1__edc_0_15_identity_hub.sql` guards its changes to
these two tables on table existence.

## Configuration

| Property | Default | Description | Source file |
|----------|---------|-------------|-------------|
| `edc.migration.datasource.identityhub` | `default` (not required) | Datasource the identity-hub migrations are applied to. | `src/main/java/org/eclipse/dse/migration/identityhub/IdentityHubMigrationExtension.java` |

## Behavior

### Where the 0.15 delta comes from

Not ported from MR !69, which only covered the control-plane and data-plane. It was derived from the DDL diff between
the upstream tags `v0.14.0` and `v0.15.0` of the IdentityHub repository.

### Backfill decisions

Three columns cannot simply be added, and the value chosen for existing rows is a judgement call rather than a
mechanical one. They are the parts of this module most worth reviewing.

| Column | Value | Reasoning |
|---|---|---|
| `credential_resource.usage` | `StatusList` when the VC type contains `BitstringStatusListCredential`, otherwise `Holder` | The value is read back with `CredentialUsage.valueOf()`, so it must match the enum constant exactly, not the lowercase spelling in the upstream column comment. The third constant, `IssuanceTracking`, is new in 0.15 and no 0.14 code path could have produced it. |
| `keypair_resource.usage` | `["sign_credentials","sign_presentation","sign_token"]` | 0.14 key pairs carried no usage restriction and were eligible for every operation. Granting less would silently disable signing paths that worked before the upgrade. `KeyPairResource.Builder` rejects an empty set, so leaving it empty is not an option. The JSON names come from `KeyPairUsage`'s `@JsonProperty`. |
| `edc_sts_client.participant_context_id` | the row's own `id` | Derived from the data, not from configuration: 0.14 created the account with `.id(manifest.getParticipantId())`, so the primary key already holds the participant context id. 0.15 keeps the same convention for `name`, so the two agree after the upgrade. |

`PostgresFlywayMigrationTest.backfills_fillEveryExistingRow` asserts each of these against seeded rows, including both
branches of the `credential_resource` case.

### Destructive step

`edc_sts_client.private_key_alias` and `public_key_reference` are dropped. Both fields were removed from the `StsAccount`
model in 0.15, because key material is held by the keypair resource now. Nothing reads them after the upgrade, and the
aliases they pointed at are still in the vault. It remains the only place in these migrations where a column holding a
pointer to vault material is dropped rather than migrated, and it is worth a second look before the 0.15 rollout.

## Tests

- `IdentityHubMigrationExtensionTest` (`src/test/java/org/eclipse/dse/migration/identityhub/`): scripts exist where the
  extension says, and the extension is declared for service loading.
- The migration itself is tested in `flyway-core`: `PostgresFlywayMigrationTest`, `PostgresBaselineMigrationTest` and
  `PostgresMigrationReplayTest` (`extensions/common/migration/flyway-core/src/test/java/org/eclipse/dse/migration/flyway/`).

## References

- Domain README: [Identity Hub](../README.md)
- [Flyway core README](../../common/migration/flyway-core/README.md)
- [Issuer service migration README](../../issuer-service/issuer-service-migration/README.md)
