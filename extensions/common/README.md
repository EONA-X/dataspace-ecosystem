# Common

## Purpose

The `common` domain holds the building blocks reused by every other domain (control-plane, data-plane,
identity-hub, issuer-service, telemetry-agent, federated-catalog): the database migration framework,
the DSE ODRL policy functions, the single-participant vault seed, and a few small cross-cutting
extensions. Nothing here is a runtime on its own; launchers pull these modules in through their
`build.gradle.kts`.

## Architecture and modules

| Path | Role |
|------|------|
| `core/common` | Only contains `core/common/telemetry-record-store`: a default in-memory `TelemetryRecordStore` (testing purposes, per its javadoc). |
| `spi/common-spi` | DSE constants shared across domains (`CoreConstants`, `MembershipTypes`: DSE namespaces, `FullMember` / `External`). |
| `spi/migration-spi` | Neutral migration contract: `MigrationRegistry` extension point and the `MigrationSet(moduleName, dataSourceName, location, shared)` record. |
| [`extensions/common/metrics/custom-micrometer`](metrics/custom-micrometer/README.md) | Micrometer instrumentation with DSE latency SLO buckets. |
| `extensions/common/migration` | [`flyway-core`](migration/flyway-core/README.md) (runs registered sets with Flyway, optional barrier) and [`migration-shared`](migration/migration-shared/README.md) (set for objects owned by no single store, today `edc_lease`). |
| [`extensions/common/noop-discovery-service`](noop-discovery-service/README.md) | Default `DiscoveryService` that always fails, for runtimes without a control plane (EDC 0.18 DCP core requires one). Only in the telemetry-agent base. |
| [`extensions/common/odrl-policy-did-validation`](odrl-policy-did-validation/README.md) | Adds a `ContractRequest` validator that rejects an `assigner` that is not a DID. |
| [`extensions/common/participant-context-single-vault-seed`](participant-context-single-vault-seed/README.md) | Single-participant context for a runtime, and seeding of its HashiCorp Vault configuration. |
| [`extensions/common/policies`](policies/README.md) | DSE ODRL constraint functions (membership, VC claims), IATP scope patch. |
| [`extensions/common/store/sql/telemetry-store-sql`](store/sql/telemetry-store-sql/README.md) | SQL persistence for telemetry records. |
| [`extensions/common/vc-revocation-patch`](vc-revocation-patch/README.md) | Registers no-op `RevocationListService`s for `StatusList2021Status` and `BitstringStatusListStatus`: revocation checks are disabled when it is on the classpath. It has no `@Extension` annotation. |
| `scripts/sql` | Manual SQL scripts under `scripts/sql/migrations/authority` and `scripts/sql/migrations/participant` (see Operations). |
| `resources` | `resources/openapi` (merged `openapi.yaml` and `yaml/`), `resources/checkstyle.xml`, `resources/suppressions.xml`, `resources/edc-codestyle.editorconfig`. |

### What other domains depend on

Read from the launchers' `build.gradle.kts` (read-only evidence):

- **Migration framework.** Control-plane, data-plane, identity-hub, issuer-service and telemetry-agent
  PostgreSQL launchers add `extensions/common/migration/flyway-core` and
  `extensions/common/migration/migration-shared` at runtime, plus their own migration module that
  implements `spi/migration-spi`. See [flyway-core/README.md](migration/flyway-core/README.md).
- **Policies.** Used by the control-plane, federated-catalog, federated-catalog-filter,
  telemetry-service and telemetry-agent bases, by `core/telemetry-agent-core` and by
  `extensions/federated-catalog/filter`. Details in [policies/README.md](policies/README.md).
- **Vault seed.** Used by the control-plane, data-plane, issuer-service, telemetry-agent,
  telemetry-service, telemetry-storage, telemetry-csv-manager, federated-catalog and
  federated-catalog-filter bases. Not by identity-hub (its store must be writable).
- **DID validation.** Only the control-plane base.
- **Revocation patch.** Control-plane, identity-hub, issuer-service, federated-catalog(-filter), telemetry-agent and telemetry-service bases.
- **Telemetry record stores.** `telemetry-store-sql` in the data-plane and telemetry-agent PostgreSQL launchers, and transitively in `data-plane-base` through `extensions/data-plane/data-plane-data-consumption-metrics` (`implementation` dependency); the in-memory store in `data-plane-base` and `core/telemetry-agent-core`.

## Configuration

Properties are documented in the module READMEs, next to the code that reads them.

| Module | Properties |
|--------|------------|
| [flyway-core](migration/flyway-core/README.md) | `edc.migration.enabled`, `edc.migration.lock.retry.count`, `edc.migration.barrier.expected-modules`, `edc.migration.barrier.timeout-seconds`, `edc.participant.id`, `edc.datasource.<name>.*` |
| [migration-shared](migration/migration-shared/README.md) | `edc.migration.datasource.shared` |
| [participant-context-single-vault-seed](participant-context-single-vault-seed/README.md) | `edc.participant.id`, `edc.participant.context.id`, `edc.vault.hashicorp.url`, `.token`, `.folder` |
| [telemetry-store-sql](store/sql/telemetry-store-sql/README.md) | `edc.datasource.telemetry.record` |

[policies](policies/README.md), [odrl-policy-did-validation](odrl-policy-did-validation/README.md),
[vc-revocation-patch](vc-revocation-patch/README.md), [noop-discovery-service](noop-discovery-service/README.md) and
[custom-micrometer](metrics/custom-micrometer/README.md) define no `@Setting`.

`edc.sql.schema.autocreate` is not defined in this domain. Its default is `false` (upstream default in
`SqlSchemaBootstrapperExtension`; no launcher of this repository overrides it), so the 0.14.0 baseline migrations own
table creation (ticket #605). Runtimes without a migration set (federated-catalog,
federated-catalog-filter, telemetry-service, telemetry-storage, telemetry-csv-manager) need `edc.sql.schema.autocreate=true` at deployment to get their tables.
See [flyway-core/README.md](migration/flyway-core/README.md).

## Main flows

### Flyway migration across domains

Each domain's migration module registers a `MigrationSet` in `initialize()`; `flyway-core` runs one
Flyway pass per datasource in `prepare()`, optionally behind a two-phase barrier so that the shared
set is applied only once every runtime on the database has applied its own sets. Full description,
sequence diagram and what a launcher must wire:
[flyway-core/README.md](migration/flyway-core/README.md).

### ODRL policy evaluation with DID validation

Two independent pieces act at different moments:

1. **At contract request creation** (management API), the validator registered by
   `extensions/common/odrl-policy-did-validation/src/main/java/org/eclipse/dse/iam/validation/OdrlPolicyDidValidationExtension.java`
   in `JsonObjectValidatorRegistry` checks the `ContractRequest`: `counterPartyAddress`, `protocol` and
   `target` are mandatory, `policy` is a mandatory object of type `Offer`, and its `assigner` is
   mandatory with an `@id` matching `^did:[a-z0-9]+:[^:]+.*$`
   (`OdrlPolicyDidValidator.java`). Blank values are left to the mandatory check.
2. **At evaluation time**, the constraint functions of `extensions/common/policies` evaluate
   membership and VC claims, and `IatpPatchExtension` makes the right credential types be requested
   from the holder. Each term is bound to its own scopes (`PolicyEvaluationExtension.registerBindings`):
   `Membership` to catalog, negotiation, transfer and catalog discovery; `GenericClaim` to negotiation
   and transfer only; `RestrictedDiscoveryClaim` to catalog discovery, negotiation and transfer. DSE
   terms are described in [policies/README.md](policies/README.md); generic ODRL syntax, and what this
   dataspace binds, in [docs/reference/odrl-cheatsheet.md](../../docs/reference/odrl-cheatsheet.md).

## Operations

- **Migration barrier.** Coordination table `dse_migration_barrier`, polled every 500 ms
  (`MigrationBarrier.java`); a timeout fails the boot.
- **History.** One `flyway_schema_history` table per database, shared by every runtime writing to it.
- **Disabling.** `edc.migration.enabled=false` skips all migrations (debugging only).
- **Manual scripts.** `scripts/sql/migrations/authority/eclipse-edc-0140.sql`,
  `scripts/sql/migrations/authority/dse-add-groups-in-mebmership-attestation.sql` (the "mebmership"
  spelling is the real file name) and `scripts/sql/migrations/participant/eclipse-edc-0140.sql`. They
  are not referenced by any code or CI job of this repository. They are one-shot `ALTER TABLE` upgrades of a pre-0.14
  schema (`eclipse-edc-0140.sql`: `credential_definitions.format`, `edc_holder_credentialrequest.ids_and_formats`,
  `edc_data_plane`; `dse-add-groups-...`: `membership_attestation.groups`). The Flyway 0.14.0 baselines
  (`V20260801.*`, with `groups` in `V20260801.5`) create that end state on a fresh database, but use
  `CREATE TABLE IF NOT EXISTS` and add no column to an existing table: only a database still on the
  pre-0.14 schema needs these scripts, run by hand before the Flyway sets.
- **Revocation.** With `vc-revocation-patch` on the classpath, status-list revocation checks always
  pass. It is in the control-plane, identity-hub, issuer-service, federated-catalog,
  federated-catalog-filter, telemetry-agent and telemetry-service bases, with no switch: every environment
  running these images skips revocation checks. See [vc-revocation-patch](vc-revocation-patch/README.md).
- **Boot budget.** Probe and lock-wait sizing is in [flyway-core/README.md](migration/flyway-core/README.md).

## References

- Module READMEs: see the table in "Architecture and modules". Each carries the sections of
  `docs/templates/MODULE_README_TEMPLATE.md` (Purpose, Usage, Configuration, Tests, References);
  `flyway-core` and `policies` keep additional sections between them.
- [ODRL cheat sheet](../../docs/reference/odrl-cheatsheet.md): generic ODRL syntax and the actions and
  left operands bound in this dataspace. DSE terms in detail: [policies/README.md](policies/README.md).
- Checkstyle: the suppressions in force are `resources/suppressions.xml`, loaded by `SuppressionFilter` in
  `resources/checkstyle.xml` as `${config_loc}/suppressions.xml` (`configDirectory` is `resources/`, root
  `build.gradle.kts`). The root `build.gradle.kts` also sets `org.checkstyle.google.suppressionfilter.config` and
  `checkstyle.suppressions.file` to `resources/checkstyle-suppressions.xml`, which does not exist; `checkstyle.xml`
  references neither property, so they have no effect. The only other property it reads,
  `org.checkstyle.google.suppressionxpathfilter.config`, is unset and optional.
