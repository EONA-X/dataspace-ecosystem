# Kafka Telemetry Record Publisher

## Purpose

Provides the Kafka implementation of `TelemetryRecordPublisherFactory`: the telemetry agent publishes its
telemetry records to a Kafka topic with it.

## Usage

Extension class: `org.eclipse.dse.edc.telemetry.KafkaTelemetryRecordPublisherExtension`
(`Kafka Telemetry Publisher Extension`). It provides a `TelemetryRecordPublisherFactory` through `@Provider`.
The `KafkaProducer` is created lazily on the first call of the factory and shared afterwards. `shutdown()` closes
it with a 30 s timeout. Records are sent by `KafkaTelemetryRecordPublisher`.

## Configuration

| Property | Default | Description | Source file |
|----------|---------|-------------|-------------|
| `dse.telemetryagent.kafka.bootstrap.servers` | none (required) | Kafka bootstrap servers. | `KafkaTelemetryRecordPublisherExtension.java` |
| `dse.telemetryagent.kafka.topic` | `telemetry` | Topic to publish to. | `KafkaTelemetryRecordPublisherExtension.java` |
| `dse.telemetryagent.kafka.security.protocol` | `SASL_PLAINTEXT` | Kafka `security.protocol`. SSL settings apply only for `SASL_SSL`. | `KafkaTelemetryRecordPublisherExtension.java` |
| `dse.telemetryagent.kafka.sasl.mechanism` | `PLAIN` | SASL mechanism. | `KafkaTelemetryRecordPublisherExtension.java` |
| `dse.telemetryagent.kafka.sasl.username` | none (required) | SASL/PLAIN username. | `KafkaTelemetryRecordPublisherExtension.java` |
| `dse.telemetryagent.kafka.sasl.password` | none (required) | SASL/PLAIN password. | `KafkaTelemetryRecordPublisherExtension.java` |
| `dse.telemetryagent.kafka.ssl.truststore.location` | none | Truststore file. | `KafkaTelemetryRecordPublisherExtension.java` |
| `dse.telemetryagent.kafka.ssl.truststore.type` | `PEM` | `JKS`, `PKCS12` or `PEM`, case-insensitive. Any other value fails producer creation with `IllegalArgumentException`, but only when the protocol is `SASL_SSL` (location not needed). | `KafkaTelemetryRecordPublisherExtension.java`, `SslTruststoreType.java` |
| `dse.telemetryagent.kafka.ssl.truststore.password` | none | Truststore password. Ignored when the type is `PEM`. | `KafkaTelemetryRecordPublisherExtension.java`, `SslTruststoreType.java` |

## Behavior

- Fixed producer settings: `acks=all`, `retries=3`, string key and value serializers.
- The producer is created lazily, when the telemetry agent first asks the factory for a publisher (it needs
  received records and a cached token). The truststore type is parsed then, not at startup. The producer stays null
  after a failure, so the error repeats on each agent cycle.
- `SslTruststoreType` is a copy of the enum in the storage consumer module. Keep both in sync. It is duplicated on
  purpose: a shared `telemetry-common` module for a small, stable enum (Kafka has three truststore types) costs more
  than it saves, and `spi:telemetry-agent-spi` holds service contracts, not Kafka configuration. Revisit if more Kafka
  logic is shared, for example the SASL_SSL property building.
- Defaults differ from the storage consumer: this module defaults to `SASL_PLAINTEXT` and `PLAIN` and requires
  SASL credentials, the consumer defaults to `PLAINTEXT` and has no default mechanism.

## Tests

`src/test/java/org/eclipse/dse/edc/telemetry/` (Testcontainers integration tests need Docker). Run with
`./gradlew :extensions:telemetry-agent:kafka-telemetry-record-publisher:test`.
Test fixtures: `extensions/telemetry-test-utils` (`KafkaSslTestFixtures`, `KafkaTestUtils`).

## References

- Domain README: [Telemetry](../../../docs/telemetry/README.md)
- Guide: [Configure Kafka SASL_SSL](../../../docs/telemetry/guides/configure-kafka-sasl-ssl.md)
- Consumer side: [Telemetry Storage Kafka Consumer](../../telemetry-storage/telemetry-storage-kafka-consumer/README.md)
