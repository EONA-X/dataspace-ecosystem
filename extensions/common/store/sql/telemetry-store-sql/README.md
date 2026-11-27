# SQL Telemetry Record

## Purpose

Provides SQL persistence for telemetry records (`TelemetryRecordStore`).

## Usage

Class: `org.eclipse.edc.telemetry.store.sql.SqlTelemetryRecordStoreExtension` ("SQL Telemetry Record
Store"). It provides `TelemetryRecordStore` and uses the PostgreSQL statements in
`schema/postgres/PostgresTelemetryRecordStatements.java` unless another `TelemetryRecordStatements` is
injected. Used by the data-plane and telemetry-agent PostgreSQL launchers (`runtimeOnly`). It is also
reached transitively from `launchers/data-plane/data-plane-base`, through the `implementation`
dependency of `extensions/data-plane/data-plane-data-consumption-metrics`.

The [schema](src/main/resources/telemetry-record-schema.sql) (`edc_lease` in its 0.15 shape and
`edc_telemetry_record`) is registered with `SqlSchemaBootstrapper` when the store is provided. The
bootstrapper only runs it with `edc.sql.schema.autocreate=true`. The PostgreSQL launchers run with
`autocreate=false`: there, the data-plane-migration baseline
(`V20260801.2__baseline_edc_0_14_0.sql`) creates `edc_telemetry_record` and later migrations evolve it
(see [data-plane-migration](../../../../data-plane/data-plane-migration/README.md)). The PlantUML source
of the diagram is in [docs/er.puml](docs/er.puml).

```plantuml
@startuml
entity edc_telemetry_record {
  * record_id: string <<PK>>
  * type: string
  properties: string <<json>>
  * state: int
  * state_count: int
  state_time_stamp: long
  * created_at: long
  * updated_at: long
  trace_context: string <<json>>
  error_detail: string
  --
}

entity edc_lease {
  * resource_id: string <<PK>>
  * resource_kind: string <<PK>>
  * leased_by: string
  leased_at: long
  * lease_duration: int
  --
}
@enduml
```

`*` marks a `NOT NULL` column. `properties` defaults to `'{}'` and `lease_duration` to `60000`.

## Behavior

`save` on an existing record first breaks its lease. If another runtime holds the lease, the break fails and `save`
returns `StoreResult.alreadyLeased(...)` without updating the row (EDC 0.18; before, it threw
`IllegalStateException`). A caller must check the result: the update is not applied.

## Configuration

| Property | Default | Description | Source file |
|----------|---------|-------------|-------------|
| `edc.datasource.telemetry.record` | `default` (`DataSourceRegistry.DEFAULT_DATASOURCE`) | Datasource used by this extension. | `src/main/java/org/eclipse/edc/telemetry/store/sql/SqlTelemetryRecordStoreExtension.java` |

## Tests

`src/test/java/org/eclipse/edc/telemetry/store/sql/PostgresTelemetryRecordStoreTest.java`. Run with
`./gradlew :extensions:common:store:sql:telemetry-store-sql:test`. It is a `@ComponentTest` using the
upstream `PostgresqlStoreSetupExtension` (EDC `sql-test-fixtures`), which starts a Testcontainers
`postgres:17.3` container, so Docker is required. `unit-tests.gradle` excludes it (`ComponentTest` tag,
`Postgres*` name); `integration-tests.gradle` includes it.

## References

- Domain README: [common](../../../README.md).
