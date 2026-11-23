# Telemetry

## Purpose

Telemetry collects contract and data-transfer information from the participants' connectors and stores it for the
billing system. The pipeline is: telemetry agent, Kafka, telemetry storage, database.

## Architecture and modules

```
Telemetry agent --publish--> Kafka topic (telemetry) --consume--> Telemetry storage --save--> PostgreSQL
 (SASL/PLAIN, SASL_SSL)                                         (TelemetryEventStore)
```

| Module | Role | README |
|--------|------|--------|
| `extensions/telemetry-agent/kafka-telemetry-record-publisher` | Agent side: publishes records to Kafka. | [README](../../extensions/telemetry-agent/kafka-telemetry-record-publisher/README.md) |
| `extensions/telemetry-storage/telemetry-storage-kafka-consumer` | Storage side: consumes the topic, persists events. | [README](../../extensions/telemetry-storage/telemetry-storage-kafka-consumer/README.md) |
| `extensions/telemetry-agent/telemetry-agent-migration` | Migration barrier signal for the agent. | [README](../../extensions/telemetry-agent/telemetry-agent-migration/README.md) |
| `extensions/common/store/sql/telemetry-store-sql` | SQL store for agent telemetry records. | [README](../../extensions/common/store/sql/telemetry-store-sql/README.md) |
| `extensions/telemetry-storage/telemetry-storage-store-sql`, `telemetry-storage-api` | Event store and API of telemetry storage. | TODO: confirm (no README yet) |
| `extensions/telemetry-test-utils` | Kafka test fixtures (`KafkaSslTestFixtures`, `KafkaTestUtils`). | none |

Helm charts live in the `dataspace-charts` repository (`charts/telemetry-agent`, `charts/telemetry-storage`).

## Configuration

Properties live in the module READMEs, not here. Entry points:

- Agent: `dse.telemetryagent.kafka.*`, see the [publisher README](../../extensions/telemetry-agent/kafka-telemetry-record-publisher/README.md).
- Storage: `dse.telemetrystorage.kafka.*`, see the [consumer README](../../extensions/telemetry-storage/telemetry-storage-kafka-consumer/README.md).

## Main flows

1. The agent builds a telemetry record and the publisher sends it to the topic with `acks=all`.
2. The consumer polls the topic in group `telemetry-storage-group` and maps each record to a telemetry event.
3. The event is saved. Duplicates are skipped, unparseable records are skipped and logged, transient store
   failures are retried, then the consumer stops until restart (see the consumer README, Behavior).
4. Offsets are committed per batch only after the records are handled, so a crash re-delivers the current batch.
   A failed commit is only logged, so more than one batch can be re-read. Duplicates are absorbed by the store, which
   answers `ALREADY_EXISTS` for an identical id or contract/participant/timestamp.

### Why the two sides differ

The agent and the storage were configured independently and their defaults diverge:

| Setting | Agent | Storage |
|---------|-------|---------|
| Protocol default | `SASL_PLAINTEXT` | `PLAINTEXT` |
| SASL mechanism default | `PLAIN` | none (required outside `PLAINTEXT`) |
| SASL credentials | required | optional as settings, required in practice outside `PLAINTEXT` (the JAAS config is always built, with the literal `null` when missing) |
| `PLAINTEXT` comparison | not applicable | case-sensitive (`plaintext` enters the SASL branch) |
| TLS applied when | protocol is `SASL_SSL` (case-insensitive) | protocol is not `PLAINTEXT` and a truststore location is set |

The telemetry-storage chart sets `SASL_SSL`, `PLAIN`, `/etc/tls-kafka/ca.crt` and `PEM` by default. The
telemetry-agent chart sets none of them unless `env.*` is filled (its `default` values sit inside an `if`, see
KI-26), so the Java defaults apply to the agent: `SASL_PLAINTEXT`.

### Truststore types

Kafka accepts `JKS`, `PKCS12` and `PEM` for `ssl.truststore.type`. `JKS` and `PKCS12` may take a password, `PEM`
may not: Kafka fails with `SSL trust store password cannot be specified for PEM format`. Both modules therefore drop
a configured truststore password when the type is `PEM` (enum `SslTruststoreType`, `passwordAllowed`), and reject an
unknown type with an `IllegalArgumentException`. The check runs only when the truststore is applied: for the consumer
when the protocol is not `PLAINTEXT` and a location is set, for the agent when the protocol is `SASL_SSL`.

The enum is duplicated in both modules instead of living in a shared `telemetry-common` module: it is small and
stable, and a new module (with its README and build entry) costs more than it saves. Revisit if more Kafka logic,
such as the SASL_SSL property building, becomes shared.

## Operations

- Consumer stopped after `MAX RETRIES EXHAUSTED`: the database was unavailable. Restart the telemetry storage once it
  is back. Unhandled records are re-read from the last committed offset.
- `PERMANENT ERROR` followed by `SKIPPING message at offset`: a record could not be parsed or mapped. It is skipped
  on purpose.
- Chart overrides of the Kafka env variables are affected by known issues in
  `dataspace-charts/docs/reference/known-issues.md`: KI-25 (storage truststore overrides fail the rendering) and
  KI-26 (security protocol and SASL mechanism in both charts, truststore variables in the agent chart, are emitted
  twice).

## References

- [Guide: configure Kafka SASL_SSL](guides/configure-kafka-sasl-ssl.md)
- [Documentation guide](../README.md)
- Kafka client SSL configuration: `ssl.truststore.type`, `ssl.truststore.password` in the Apache Kafka documentation.
