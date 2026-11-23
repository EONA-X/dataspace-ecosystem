# Guide: configure Kafka SASL_SSL for telemetry

Goal: make the telemetry agent publish to a TLS-protected Kafka broker with SASL/PLAIN, and the telemetry storage
consume from it, using the broker's CA certificate as a PEM truststore.

Background and defaults: [Telemetry](../README.md).

## Prerequisites

- A broker listener with SASL/PLAIN over TLS, and a SASL user for each side.
- The broker CA certificate as `ca.crt`.

## Steps

### 1. Telemetry agent

Set these properties (as `DSE_TELEMETRYAGENT_KAFKA_*` environment variables in a container):

```properties
dse.telemetryagent.kafka.bootstrap.servers=kafka:9093
dse.telemetryagent.kafka.security.protocol=SASL_SSL
dse.telemetryagent.kafka.sasl.mechanism=PLAIN
dse.telemetryagent.kafka.sasl.username=<user>
dse.telemetryagent.kafka.sasl.password=<password>
dse.telemetryagent.kafka.ssl.truststore.location=/etc/tls-kafka/ca.crt
dse.telemetryagent.kafka.ssl.truststore.type=PEM
```

The protocol must be `SASL_SSL`: the agent ignores the truststore for any other value.

### 2. Telemetry storage

```properties
dse.telemetrystorage.kafka.bootstrap.servers=kafka:9093
dse.telemetrystorage.kafka.security.protocol=SASL_SSL
dse.telemetrystorage.kafka.sasl.mechanism=PLAIN
dse.telemetrystorage.kafka.sasl.username=<user>
dse.telemetrystorage.kafka.sasl.password=<password>
dse.telemetrystorage.kafka.ssl.truststore.location=/etc/tls-kafka/ca.crt
dse.telemetrystorage.kafka.ssl.truststore.type=PEM
```

The mechanism is mandatory here: without it startup fails with a null pointer exception. The SASL username and
password are also needed in practice.

### 3. With the Helm charts

Both charts mount the CA secret at `/etc/tls-kafka` (key `ca.crt`):

- storage: `telemetrystorage.kafka.ssl.caSecretName`, falls back to `kafka-ca-config`. Protocol, mechanism, truststore
  location and type default to `SASL_SSL`, `PLAIN`, `/etc/tls-kafka/ca.crt` and `PEM`, so use the defaults. SASL
  credentials come from the secret `telemetrystorage.kafka.sasl.credentials.secret.name`. Setting any of
  `env.DSE_TELEMETRYSTORAGE_KAFKA_SSL_TRUSTSTORE_{LOCATION,TYPE,PASSWORD}` fails the rendering (KI-25).
- agent: `telemetryagent.kafka.ssl.caSecretName`, falls back to `ovh-tls-secret`. The chart sets no protocol or
  truststore location by default, so set `telemetryagent.env.DSE_TELEMETRYAGENT_KAFKA_SECURITY_PROTOCOL=SASL_SSL` and
  `telemetryagent.env.DSE_TELEMETRYAGENT_KAFKA_SSL_TRUSTSTORE_LOCATION=/etc/tls-kafka/ca.crt`. These variables are
  emitted twice (KI-26), see `dataspace-charts/docs/reference/known-issues.md`.

## Using a JKS or PKCS12 truststore

Set `truststore.type` to `JKS` or `PKCS12`, point `truststore.location` at the file and set `truststore.password`.
The type is case-insensitive. With `PEM`, a configured password is ignored.

Through the Helm charts this works for the agent only (with the KI-26 duplication). For the storage chart, set the
Java properties by another route until KI-25 is fixed.

## Check

- Agent log: `Kafka telemetry producer connected to: <bootstrap servers>`.
- Storage log: `Kafka telemetry consumer started for topic: telemetry (group: telemetry-storage-group)`.
- Wrong password with a `JKS`/`PKCS12` store: the client fails with `password was incorrect`.
- Unknown type: `Unsupported Kafka SSL truststore type '<value>', expected one of [JKS, PKCS12, PEM]`.
