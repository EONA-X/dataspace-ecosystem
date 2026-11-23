# Telemetry Storage Kafka Consumer

## Purpose

Consumes telemetry records from a Kafka topic and persists them as telemetry events in the
`TelemetryEventStore`. It is the receiving end of the telemetry pipeline used for billing.

## Usage

Extension class: `org.eclipse.dse.edc.telemetrystorage.KafkaTelemetryConsumerExtension`
(`Kafka Telemetry Consumer`). It injects `TelemetryEventStore`, `TypeManager` and `Monitor`, and runs a single
daemon thread (`kafka-telemetry-consumer`) that polls the topic from `start()` until `shutdown()`.
Each record is deserialized to `TelemetryRecord`, mapped by `TelemetryEventMapper` and saved with
`TelemetryEventStore.save`.

## Configuration

| Property | Default | Description | Source file |
|----------|---------|-------------|-------------|
| `dse.telemetrystorage.kafka.bootstrap.servers` | none (required) | Kafka bootstrap servers. | `KafkaTelemetryConsumerExtension.java` |
| `dse.telemetrystorage.kafka.topic` | `telemetry` | Topic to consume. | `KafkaTelemetryConsumerExtension.java` |
| `dse.telemetrystorage.kafka.group.id` | `telemetry-storage-group` | Consumer group id. | `KafkaTelemetryConsumerExtension.java` |
| `dse.telemetrystorage.kafka.security.protocol` | `PLAINTEXT` | Kafka `security.protocol`. SASL and SSL settings below apply only when it is not `PLAINTEXT`. The comparison is case-sensitive. | `KafkaTelemetryConsumerExtension.java` |
| `dse.telemetrystorage.kafka.sasl.mechanism` | none | SASL mechanism (for example `PLAIN`). Must be set when the protocol is not `PLAINTEXT`. | `KafkaTelemetryConsumerExtension.java` |
| `dse.telemetrystorage.kafka.sasl.username` | none | SASL/PLAIN username (JAAS `PlainLoginModule`). Required in practice outside `PLAINTEXT`: the JAAS config is always built, with the literal `null` when missing. | `KafkaTelemetryConsumerExtension.java` |
| `dse.telemetrystorage.kafka.sasl.password` | none | SASL/PLAIN password. Required in practice outside `PLAINTEXT`, same reason as the username. | `KafkaTelemetryConsumerExtension.java` |
| `dse.telemetrystorage.kafka.ssl.truststore.location` | none | Truststore file. SSL settings are applied only when this is set. | `KafkaTelemetryConsumerExtension.java` |
| `dse.telemetrystorage.kafka.ssl.truststore.type` | `PEM` | `JKS`, `PKCS12` or `PEM`, case-insensitive. Any other value fails `start()` with `IllegalArgumentException`, but only when the protocol is not `PLAINTEXT` and a location is set. | `KafkaTelemetryConsumerExtension.java`, `SslTruststoreType.java` |
| `dse.telemetrystorage.kafka.ssl.truststore.password` | none | Truststore password. Ignored when the type is `PEM`, because Kafka rejects a password for PEM. | `KafkaTelemetryConsumerExtension.java`, `SslTruststoreType.java` |

## Behavior

- Fixed consumer settings: `enable.auto.commit=false`, `auto.offset.reset=earliest`.
- Offsets are committed once per batch, after the records are handled. A record is handled when it is persisted,
  already exists (`ALREADY_EXISTS`, logged as duplicate) or fails permanently (unparseable or unmappable,
  logged `SEVERE` and skipped).
- Transient store failures give 5 attempts in total, each failure followed by a wait of 1, 2, 4, 8 and 16 s
  (doubling, capped at 30 s). After the last failure the consumer stops until the runtime restarts, and offsets of
  records already handled in the batch are committed.
- Retries can block the poll thread for about 31 s. Keep `max.poll.interval.ms` above that (the Kafka default
  of 5 minutes is enough).
- Truststore password rule: `SslTruststoreType` carries `passwordAllowed` (`JKS` and `PKCS12` true, `PEM` false).
  A password configured with a `PEM` truststore is dropped silently.

## Tests

`src/test/java/org/eclipse/dse/edc/telemetrystorage/`:
`KafkaTelemetryConsumerExtensionTest` (no broker), `KafkaTelemetryConsumerExtensionIntegrationTest` and
`KafkaTelemetryConsumerSaslSslIntegrationTest` (Testcontainers, need Docker). Run with
`./gradlew :extensions:telemetry-storage:telemetry-storage-kafka-consumer:test`.

## References

- Domain README: [Telemetry](../../../docs/telemetry/README.md)
- Guide: [Configure Kafka SASL_SSL](../../../docs/telemetry/guides/configure-kafka-sasl-ssl.md)
- Producer side: [Kafka Telemetry Record Publisher](../../telemetry-agent/kafka-telemetry-record-publisher/README.md)
