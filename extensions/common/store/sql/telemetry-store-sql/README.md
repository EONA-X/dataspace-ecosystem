# SQL Telemetry Record

## Purpose

Provides SQL persistence for telemetry records (`TelemetryRecordStore`).

## Usage

Class: `org.eclipse.edc.telemetry.store.sql.SqlTelemetryRecordStoreExtension` ("SQL Telemetry Record
Store"). It provides `TelemetryRecordStore` and uses the PostgreSQL statements in
`schema/postgres/PostgresTelemetryRecordStatements.java` unless another `TelemetryRecordStatements` is
injected. Used by the data-plane and telemetry-agent PostgreSQL launchers.

Apply this [schema](src/main/resources/telemetry-record-schema.sql) to your SQL database before the first
start. The PlantUML source of the diagram is in [docs/er.puml](docs/er.puml).

```plantuml
@startuml
entity edc_telemetry_record {
  * record_id: string <<PK>>
  * properties: string <<json>>
  * state: int
  * state_count: int
  * state_time_stamp: long
  * created_at: long
  * updated_at: long
  * trace_context: string <<json>>
  * error_detail: string
  --
}
@enduml
```

## Configuration

| Property | Default | Description | Source file |
|----------|---------|-------------|-------------|
| `edc.datasource.telemetry.record` | `default` (`DataSourceRegistry.DEFAULT_DATASOURCE`) | Datasource used by this extension. | `src/main/java/org/eclipse/edc/telemetry/store/sql/SqlTelemetryRecordStoreExtension.java` |

## Tests

`src/test/java/org/eclipse/edc/telemetry/store/sql/PostgresTelemetryRecordStoreTest.java`. Run with
`./gradlew :extensions:common:store:sql:telemetry-store-sql:test`. It is a `@ComponentTest` using
`PostgresqlStoreSetupExtension`, so it needs a PostgreSQL instance (`TODO: confirm` how the test
environment provides it).

## References

- Domain README: [common](../../../README.md).
