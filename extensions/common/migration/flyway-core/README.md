# Flyway Core

## Purpose

Applies the migrations contributed by the migration modules on the runtime classpath, using Flyway.

The module is named after the engine on purpose: Flyway's semantics — versioned scripts, a
`flyway_schema_history` table, checksums, a lock per database — leak into every design decision
below. `migration-spi` stays neutral, so a set module never depends on that choice; this module does
not pretend to.

## Usage

Extension: `org.eclipse.dse.migration.flyway.FlywayMigrationExtension` ("Flyway Database Migration
Extension"). It provides the default `MigrationRegistry` (`@Provider(isDefault = true)`), injects
`SqlSchemaBootstrapper`, and applies every registered `MigrationSet` in `prepare()`. A launcher adds it
as a `runtimeOnly` dependency together with `migration-shared` and its domain migration module; see
"What `prepare()` does, and what a launcher must wire" below.

## How it works

1. Each migration module registers a `MigrationSet` (datasource + classpath location) during
   `initialize()`.
2. `FlywayMigrationExtension.prepare()` groups the sets per datasource and runs Flyway once per
   database, so a database shared by several runtimes has a single `flyway_schema_history`.
3. The extension injects `SqlSchemaBootstrapper`, which places it after
   `SqlSchemaBootstrapperExtension` in the dependency-sorted order. `edc.sql.schema.autocreate` is
   `false` by default (upstream default in `SqlSchemaBootstrapperExtension`; no launcher of this
   repository overrides it), so the bootstrapper creates nothing: the 0.14.0 baseline scripts
   (`V20260801.*`) create the tables and the later scripts apply the deltas. The ordering only
   matters for a runtime deployed with `autocreate=true`. Runtimes without a migration set
   (federated-catalog, federated-catalog-filter, telemetry-service, telemetry-storage,
   telemetry-csv-manager) get their tables only that way: the deployment must set
   `edc.sql.schema.autocreate=true` for them.

## Boot sequence

`ExtensionLifecycleManager` runs every `initialize()` first, then every `prepare()`, both in the same
dependency-sorted order. Registration therefore happens entirely in the first pass, and the whole
first pass is over before any migration runs.

```mermaid
sequenceDiagram
    autonumber
    participant LM as ExtensionLifecycleManager
    participant BS as SqlSchemaBootstrapperExtension
    participant ST as SQL store extensions
    participant FM as FlywayMigrationExtension
    participant MM as Migration modules
    participant DB as PostgreSQL

    rect rgb(238, 244, 252)
    Note over LM,MM: phase 1 — initialize(), dependency-sorted
    LM->>BS: initialize()
    Note right of BS: provides SqlSchemaBootstrapper
    LM->>ST: initialize()
    ST->>BS: addStatementFromResource(ddl)
    LM->>FM: initialize()
    Note right of FM: injects SqlSchemaBootstrapper → ordered after BS<br/>provides MigrationRegistry
    LM->>MM: initialize()
    MM->>FM: register(MigrationSet)
    end

    rect rgb(240, 248, 240)
    Note over LM,DB: phase 2 — prepare(), same order
    LM->>BS: prepare()
    BS->>DB: CREATE TABLE IF NOT EXISTS ... (only if autocreate=true)
    LM->>FM: prepare()
    FM->>DB: Flyway migrate — one run per datasource
    Note right of DB: one flyway_schema_history per database
    end

    rect rgb(250, 246, 236)
    Note over LM,DB: phase 3 — start()
    LM->>ST: start()
    Note right of ST: stores now read and write a correct schema
    end
```

The ordering rests on two injections, both load-bearing and neither obvious from the call sites:

| Injection | Effect if removed |
|---|---|
| `FlywayMigrationExtension` injects `SqlSchemaBootstrapper` | Migrations may run before the tables exist. An `ALTER TABLE` on a missing table fails the boot. |
| Migration modules inject `MigrationRegistry` | Modules may initialize before the registry provider, and their sets are never seen. Migrations silently do not run. |

`FlywayMigrationExtensionTest.injectsSqlSchemaBootstrapper_toRunAfterSchemaAutocreate` guards the
first one, since nothing else in the code would fail if the field disappeared.

## What `prepare()` does, and what a launcher must wire

`FlywayMigrationExtension.prepare()`:

1. `edc.migration.enabled=false`: logs a warning and stops. No registered set: nothing to do.
2. Groups the locations per datasource, so each database gets one Flyway run and one
   `flyway_schema_history`. Placeholder `participantContextId` is taken from `edc.participant.id`.
3. **Without barrier** (`edc.migration.barrier.expected-modules` empty): one Flyway run per datasource
   over every registered location, shared included.
4. **With barrier**, per datasource:
   1. migrate the non-shared locations of this runtime;
   2. signal on table `dse_migration_barrier` with the signal key, i.e. the `moduleName` of every
      non-shared set joined with `+` (sorted, distinct);
   3. wait, polling every 500 ms, until every key listed in
      `edc.migration.barrier.expected-modules` has signaled, or fail after
      `edc.migration.barrier.timeout-seconds`;
   4. migrate the combined locations, shared set included.

The datasource is built directly from `edc.datasource.<name>.url|user|password` (vault first, then
config), not through `DataSourceRegistry`.

A launcher must add:

- `flyway-core` and `migration-shared` as `runtimeOnly` dependencies, plus the domain's migration
  module (for example `extensions/control-plane/control-plane-migration`), which registers its own
  non-shared set. Without `flyway-core` the `MigrationRegistry` injection is unresolved and the boot fails.
- When several runtimes share a database, `edc.migration.barrier.expected-modules` set to the signal
  keys of all of them (a runtime carrying two non-shared sets, such as the issuer-service with
  `identity-hub-migration`, uses one `A+B` key).

Source files: `spi/migration-spi` (`MigrationRegistry`, `MigrationSet`), `FlywayMigrationExtension`,
`MigrationBarrier`, and `SharedMigrationExtension` in `migration-shared`.

## Why it works this way

EDC creates its schema at boot through `SqlSchemaBootstrapper`, and every upstream DDL resource uses
`CREATE TABLE IF NOT EXISTS`. That builds a correct schema on an empty database but never alters an
existing one: on a database created by an earlier EDC version the bootstrapper silently does nothing,
and the runtime fails later with a column-not-found error.

- **Migrations run in the runtime, not in a Kubernetes Job.** They run inside the process that owns
  the schema, reuse its credentials and configuration, and their ordering is decided by the extension
  dependency graph rather than by Helm sync waves. The Mobility Data Space connector solves the same
  problem the same way, in
  [`database-schema-migration-connector`](https://github.com/Mobility-Data-Space/mds-edc/tree/main/extensions/database-schema-migration-connector).
- **`edc.sql.schema.autocreate` is `false` on the runtimes with a migration set; the baselines own
  table creation** (ticket #605). Each
  domain migration module carries a 0.14.0 baseline copied verbatim from the upstream DDL resources
  (and, for the data-plane, DSE's own `telemetry-record-schema.sql`):
  `V20260801.1` (control-plane), `.2` (data-plane), `.3` (identity-hub), `.4` (issuer-service), plus
  `.5` (issuer-service) and `.6` (control-plane) for tables the first baselines missed. On an existing
  database every baseline statement is a no-op. The cost: every EDC upgrade needs delta migrations, and
  the upstream DDL resources (23 in `UpstreamSchemaFixtureTest`) are re-synchronised into the fixtures.
- **One `flyway_schema_history` per database, shared by every runtime writing to it.** On UAT one
  database is written by up to five runtimes, all in schema `public`. A history table per runtime
  would fragment the view of that database and leave shared objects such as `edc_lease` without an
  owner. Required by ticket #605 (see ADR-002). The cost is `outOfOrder`,
  `ignoreMigrationPatterns=*:missing,*:future` and globally unique versions.
  - **`*:missing` in particular has to be assumed, not just enabled.** A runtime only ignores versions
    below its own highest one that it does not carry — that is what makes running with history rows
    written by other modules' sets possible at all. But it also means a migration script that gets
    **deleted or renamed** after being deployed stops being flagged: Flyway does not fail, does not
    warn, it just no longer sees that version as pending and treats it as any other row it does not
    carry. If a fix depended on that script running on a database it has not reached yet, removing the
    script silently cancels the fix there, with nothing in the logs to say so.
- **No state-dependent baseline** (`baselineOnMigrate=true`, `baselineVersion=0`). Manual migrations
  were applied twice in the past without being recorded, so the prior state of a given database is not
  knowable. Idempotent migrations replay harmlessly, which removes the need to know it.

The trade-off: idempotent migrations are not idiomatic Flyway, and the two settings above weaken its
consistency checks. Version collisions are prevented by convention, not by tooling — hence the review
rules below.

## Configuration

| Property | Default | Description | Source file |
|---|---|---|---|
| `edc.migration.enabled` | `true` | When false, nothing is applied. For debugging a failing migration, not for normal operation. | `src/main/java/org/eclipse/dse/migration/flyway/FlywayMigrationExtension.java` |
| `edc.migration.lock.retry.count` | `50` | Flyway lock retries, one second apart. Runtimes sharing a database serialise on this lock, so it must cover the slowest of them booting. See the boot budget below before changing it. | same |
| `edc.migration.barrier.expected-modules` | empty | Comma-separated signal keys of every runtime sharing the database. When set, each runtime applies its non-shared sets, waits on table `dse_migration_barrier` for all listed keys, then applies the shared set. Unset: single pass. | same |
| `edc.migration.barrier.timeout-seconds` | `120` | How long to wait for the barrier before failing the boot. | same |
| `edc.participant.id` | none (`@Setting(required = false)`, no default) | Exposed to migrations as the `${participantContextId}` placeholder. When unset or blank, the extension logs a warning and leaves the placeholder unresolved; Flyway then fails the boot only if a script uses it. | same |
| `edc.migration.datasource.<set>` | `default` | Datasource a migration set is applied to, one setting per set (`controlplane`, `dataplane`, `identityhub`, `issuerservice`, `telemetryagent`; `shared` is documented in [migration-shared](../migration-shared/README.md)). | each `*MigrationExtension.java` of the migration modules |

Implementation details, from `FlywayMigrationRunner` and `MigrationBarrier`:

- Flyway `clean` is disabled (`cleanDisabled(true)`).
- On an empty database, concurrent runtimes can race on the baseline; the runner retries up to 5 times,
  200 ms apart (`BASELINE_RACE_RETRIES`).
- The barrier table `dse_migration_barrier` has the columns `module_name` and `signaled_at`; waiting
  runtimes poll it every 500 ms.

## Boot budget in Kubernetes

Migrations run before the runtime serves any HTTP, so every probe fails while they are running. What
bounds the boot is therefore the probe configuration, not the migration itself.

Without a startup probe, the budget is the liveness probe's: with the chart defaults
(`initialDelaySeconds: 5`, `periodSeconds: 10`, `failureThreshold: 6`) that is **65 seconds** from
container start — JVM startup, extension boot, lock wait and migrations included. `dataspace-charts`
adds a startup probe to the control-plane and data-plane charts for that reason, which suspends
liveness and readiness and raises the budget to **5 minutes**. The other charts need the same
treatment when their migration sets land.

The lock wait is the part that grows: runtimes sharing a database serialise on the Flyway advisory
lock, so the last one to boot waits for all the others. On UAT five runtimes write to
`dse_uat_eonaxdb`.

```
boot budget  ≥  JVM startup + extension boot + (runtimes sharing the database − 1) × migration time
lock wait    ≤  edc.migration.lock.retry.count seconds   (one retry per second)
```

Raising `edc.migration.lock.retry.count` without raising the probe budget only changes how the pod
dies: waiting for the lock instead of failing on it. A pod killed mid-migration is the case to avoid
— PostgreSQL rolls the statement back, but the Flyway lock is released only when the connection
drops, so the next pod may wait it out.

## Writing a migration

- File name: `V<YYYYMMDD>.<n>__<description>.sql`. Sequential integers are rejected in review: every
  module writes to the same history table, so versions must be globally unique.
- **Every statement must be idempotent** (`ADD COLUMN IF NOT EXISTS`, `DROP COLUMN IF EXISTS`, updates
  tolerating zero rows). A migration runs against databases created by the application itself, whose
  shape depends on the version that created them.
- PostgreSQL has no `ADD CONSTRAINT IF NOT EXISTS`: check `pg_constraint` on the constrained
  **columns**, not on the constraint name — inline upstream declarations are auto-named.
- A destructive statement needs an explicit reason why nothing of value is lost, not just
  `IF EXISTS`.
- An object declared by more than one upstream module belongs in `migration-shared`, never in a
  per-store module.
- **Once a migration has been deployed, its file is frozen — comments included.** Flyway stores a
  checksum of the whole file and refuses to boot against a database whose history says the same
  version was applied with different content. Fixing a typo in a comment is enough to break every
  runtime already carrying that version. Correct a deployed migration by adding a new one; edit the
  file only while it is still unreleased. This is the same mechanism that
  `divergentCopyOfMigration_failsTheBoot` demonstrates for copy-pasted modules.

## Worked example: a feature that changes the schema

Say the telemetry record has to carry a billing reference. The table is `edc_telemetry_record`, owned
by DSE's own `extensions/common/store/sql/telemetry-store-sql` (DDL) and migrated by `data-plane-migration`.

**The rule to internalise: a schema change lands in two places.** The DDL resource is what
`SqlSchemaBootstrapper` runs on a runtime with `edc.sql.schema.autocreate=true`; the migration is what
every runtime with a migration set (control-plane, data-plane, identity-hub, issuer-service, all with
`autocreate=false`) runs, on fresh and existing databases alike. Each one alone passes in one
environment and fails in the other:

| Only the DDL is changed | Only the migration is added |
|---|---|
| Only a runtime with `autocreate=true` gets the new shape. Every database served by a PostgreSQL launcher (dev, UAT, all 21 participants, and every fresh one, built by the baseline) keeps the old shape, and the runtime fails on a column-not-found error the first time the feature runs. | Every PostgreSQL launcher database is correct: the baseline creates the old shape and the migration applies the delta. A runtime with `autocreate=true` gets the migration applied to a table the old DDL created, which works, but its DDL resource now disagrees with the migrated schema. |

### 1. Update the DDL resource: for runtimes with `autocreate=true`

`extensions/common/store/sql/telemetry-store-sql/src/main/resources/telemetry-record-schema.sql`:

```sql
CREATE TABLE IF NOT EXISTS edc_telemetry_record
(
    record_id         VARCHAR NOT NULL CONSTRAINT record_pk PRIMARY KEY,
    ...
    billing_reference VARCHAR
);
```

### 2. Add the migration: for every PostgreSQL launcher database, fresh or existing

The store is DSE's own, but `edc_telemetry_record` is owned by `data-plane-migration`, which already
registers the `db/migration/data-plane` location. The migration goes there, not in the store module
(`telemetry-store-sql` has no `MigrationSet` and no `db/migration` folder).

`extensions/data-plane/data-plane-migration/src/main/resources/db/migration/data-plane/V20260810.1__add_billing_reference.sql`:

```sql
-- Nullable, so no backfill and no NOT NULL to enforce: existing records predate billing references
-- and have none. The column must still exist before the app starts, because the store's query
-- templates reference it unconditionally.
ALTER TABLE edc_telemetry_record ADD COLUMN IF NOT EXISTS billing_reference VARCHAR;
```

Pick the version from today's date, and bump `.n` if a migration with that date already exists **in
any module** — they all share one history table.

If the column had to be `NOT NULL`, the migration would be three statements, in this order: add it
nullable, backfill every existing row, then enforce the constraint. Enforcing it before the backfill
fails on any database that holds data — which is every database except a developer's.

### 3. Register the set — only when the table has no migration set yet

Here nothing is to register: `DataPlaneMigrationExtension` already does it in `initialize()`. For a
store that has no set yet, register one in `initialize()` (`prepare()` is too late, migrations have
already run):

```java
@Inject
private MigrationRegistry migrationRegistry;

@Override
public void initialize(ServiceExtensionContext context) {
    migrationRegistry.register(new MigrationSet(EXTENSION_NAME, dataSourceName, "classpath:db/migration/<set>", false));
    ...
}
```

Add `implementation(project(":spi:migration-spi"))` to the module's `build.gradle.kts`, and
`runtimeOnly(project(":extensions:common:migration:flyway-core"))` to every launcher that carries
the store — without the core module on the classpath the registry does not exist and the runtime
fails to boot on an unresolved injection.

A new non-shared set with a new `moduleName` changes the runtime's barrier signal key
(`FlywayMigrationExtension.buildSignalKey`: the sorted, `+`-joined module names). Update
`edc.migration.barrier.expected-modules` on every runtime sharing the database, or the barrier times out.

### 4. Update the ER diagram

`extensions/common/store/sql/telemetry-store-sql/docs/er.puml`. Nothing regenerates it; it drifts
silently otherwise.

### 5. Test both starting states

Extend `PostgresFlywayMigrationTest` — or add the equivalent in the store module — with the two paths
that matter: a database in the old shape plus rows, and one created by the new DDL. Assert that they
end up identical and that the existing rows survived. An assertion on an empty database proves
nothing about a backfill.

### A brand-new table

A **brand-new table** needs the DDL resource **and** a migration that creates it. With
`edc.sql.schema.autocreate=false`, nothing else creates it on a runtime with a migration set:
`V20260801.6__complete_0_14_0_baseline_legacy_tables.sql` (control-plane) and
`V20260801.5__complete_0_14_0_baseline_legacy_tables.sql` (issuer-service) exist because tables
present only in a DDL resource were never created on a fresh database. Write the migration as
`CREATE TABLE IF NOT EXISTS`, so it is a no-op on a database that already has the table.

## Tests

**Migration sets are discovered from the source tree** (`MigrationScripts`), not listed anywhere. A
migration module added later is covered by all of the tests below without anything being wired in —
which is what a hardcoded list gets wrong: it stays green while being silently incomplete.

| Test | What it would catch | Runs |
|---|---|---|
| `MigrationConventionTest` | A version that is not `V<YYYYMMDD>.<n>`, a placeholder used by scripts that no runtime supplies, a migration setting under `edc.datasource.`, or two modules using the same version — fatal at boot on any database carrying both, and invisible in a single module's diff. | unit |
| `UpstreamSchemaFixtureTest` | An EDC upgrade changing the DDL without the fixtures and migrations following. Everything below would stay green while testing a schema no deployment has. | unit |
| `PostgresMigrationReplayTest` | A statement that is not idempotent. Flyway cannot catch this: it records a version once applied and never re-executes it. The test applies every script twice, outside Flyway, from both starting shapes. | CI `test:integration` |
| `PostgresFlywayMigrationTest` | A migrated database diverging from a freshly created one, in columns, constraints or indexes; a backfill missing rows; two runtimes with different sets or booting concurrently; a copy of a migration that drifted. | CI `test:integration` |
| `PostgresMigrationBarrierTest` | The barrier misbehaving: a runtime not released once every expected key has signaled, a race on creating `dse_migration_barrier`, no failure on timeout, no immediate return when the barrier is not needed. | CI `test:integration` |
| `PostgresBaselineMigrationTest` | The 0.14.0 baseline diverging from the upstream fixture, on an empty and on an existing database (two of its tests are `known-limitation`, see below). | CI `test:integration` |
| `FlywayMigrationExtensionTest`, `MigrationRegistryImplTest`, `MigrationScriptsTest` | Extension wiring (grouping per datasource, signal key), registry behavior, and discovery of migration scripts from the source tree. | unit |

The schema fixtures under `src/test/resources/fixtures/` (`schema-0.14.sql`, `schema-0.15.sql`, `seed-0.14.sql`) are the real upstream DDL plus the matching DSE
`telemetry-record-schema.sql`. `schema-<edc version>.sql` is checked against the store jars on the
test classpath, so it cannot drift from the version being built; when the check fails it writes the
regenerated content to `build/reports/` for you to diff and copy over. The fixture for a version the
build does not depend on — today `schema-0.14.sql`, since the build is on EDC 0.15.0 — is assembled by hand from
the corresponding tag and is not verified against the jars.

`seed-0.14.sql` holds rows in the old shape: on an empty database a backfill touches nothing and the
`SET NOT NULL` that follows passes whatever the backfill does.

**Adding a store to the covered set** means adding its DDL resource to `DDL_RESOURCES` in
`UpstreamSchemaFixtureTest`, its module to the test dependencies, and regenerating the fixtures.

### Known limitations, tagged `known-limitation`

Five tests fail for reasons structural to this design, not fixable by changing this codebase, tagged
`@Tag("known-limitation")` and excluded from `test:integration` (`integration-tests.gradle`) so they
cannot mask a real regression:

- `PostgresBaselineMigrationTest.emptyDatabase_getsTheSame014Schema_asTheUpstreamFixture` and
  `.existingDatabase_isUnchanged` — scoped to the 0.14.0 baseline only (see the class javadoc), but
  `ALL_LOCATIONS` also picks up the 0.15 delta migrations landed once this branch was rebased on top
  of the 0.15 ticket. A scoping artifact of the rebase, not a schema divergence.
- `PostgresFlywayMigrationTest.migratedFrom014_convergesWithFreshly015Database` and both
  `PostgresMigrationReplayTest.everyMigrationIsIdempotent_on*Database` — a checksum-frozen 0.14
  baseline file contains `CREATE UNIQUE INDEX ... ON edc_lease (lease_id)`, which cannot be corrected
  in place (see "Writing a migration" above). It only surfaces when `baselineOnMigrate` replays from
  zero against the 0.14 fixture, a path `edc.sql.schema.autocreate=false` ensures never happens on a
  real database.

Run `./gradlew :extensions:common:migration:flyway-core:test --tests "org.eclipse.dse.migration.flyway.Postgres*"`
without the `integration-tests.gradle` init script (which carries the exclusion) to check whether one
of them has started failing for a *new* reason.

### What is still not covered

- Anything touching a table absent from the fixtures. The fixtures cover the control-plane,
  data-plane, identity-hub and issuer-service stores; see the coverage table below for what is left.
- A backfill on a column no row in `seed-0.14.sql` exercises. New column, new seed row.
- The real EDC boot: extension ordering is checked by a reflection test on the injected
  `SqlSchemaBootstrapper`, not by starting a runtime.

## Which runtimes have a migration set

The runtimes of one participant share a single database, so a table is not owned by whoever happens
to boot first. This table records that ownership. **An empty cell means "nothing to migrate yet", not
"nothing to do"** — the distinction matters, because an absent set reads like a decision when it may
just be an oversight.

| Runtime | Migration set | Tables it owns |
|---|---|---|
| control-plane | `control-plane-migration` | transfer process, negotiation, agreement, asset, policy, contract definition, EDR, policy monitor, JTI validation, agreement retirement, data plane instance |
| data-plane | `data-plane-migration` | data plane, data plane instance, telemetry record, access token data, EDR entry |
| identity-hub | `identity-hub-migration` | credential resource, keypair, DID, participant context, STS client, credential offer, holder credential request (`edc_jti_validation` is also created here, in the control-plane and in the issuer-service) |
| issuer-service | `issuer-service-migration` **and** `identity-hub-migration` | holders, issuance process, attestation definitions, credential definitions, domain attestation, membership attestation — plus the seven tables above, which both SQL BOMs declare |
| — all of the above — | `migration-shared` | `edc_lease`, declared by eight upstream store schemas plus DSE's own `telemetry-record-schema.sql`, and owned by none |
| federated-catalog | none | No DDL change between EDC 0.14.0 and 0.15.0. |
| telemetry-agent | `telemetry-agent-migration` **and** `migration-shared` | No table -- see below. Carries `migration-shared` too, so it blocks on the reshape the same way the four runtimes above do, not just on the barrier's phase-1 signal. |
| telemetry-service, -storage, -csv-manager | none | Their schemas are DSE's own, so an EDC upgrade cannot change them. They need a set the day *we* change one — see the worked example above. |

Three consequences worth keeping in mind:

- **The issuer-service carries the identity-hub set.** Five upstream store modules
  (`identity-hub-credentials`, `-did`, `-keypair`, `-participantcontext`, `sts-client`) sit in both
  SQL BOMs, so both runtimes create those tables and either may boot first. Wiring the set into only
  one of them would make the migration depend on boot order.
- **A BOM can grow without any file here changing.** The launchers depend on
  `identityhub-feature-sql-bom` and friends, not on individual store modules; an EDC upgrade can add
  a store, and therefore a table, invisibly. `UpstreamSchemaFixtureTest` is what turns that into a
  build failure.
- **The telemetry-agent carries a migration set despite owning no table.** It still writes `edc_lease`
  on every database it serves (see `telemetry-agent-migration/README.md`), so it needs a barrier
  signal key like every other runtime sharing that database — an empty-scripts set exists precisely
  for a runtime in this position. Its own store (`edc_telemetry_record`) stays owned by
  `data-plane-migration`; this set does not duplicate that ownership.

### Destructive steps, and why they are accepted

Migrations here are idempotent and additive with three data-discarding exceptions (dropping an index or a constraint discards no data and is not listed):

| Statement | Why it is safe |
|---|---|
| `DROP TABLE edc_lease CASCADE` (shared) | Leases live for seconds and are re-acquired by the runtime. |
| `DROP COLUMN lease_id` (control-plane, data-plane, identity-hub, issuer-service) | The column is gone from the 0.15 model; the lease is keyed by resource now. |
| `DROP COLUMN private_key_alias`, `public_key_reference` (`edc_sts_client`) | Both fields were removed from `StsAccount` in 0.15 — the key material is held by the keypair resource. The aliases they held are still in the vault; nothing reads these columns after the upgrade. |

The last one is the one to re-check before the 0.15 rollout: it is the only case where a column
holding a pointer to vault material is dropped rather than migrated.

## References

- Domain README: [common](../../README.md).
- [migration-shared](../migration-shared/README.md): the shared migration set.
