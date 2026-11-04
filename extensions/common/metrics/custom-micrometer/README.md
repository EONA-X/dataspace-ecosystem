# Custom Micrometer

## Purpose

Configures the Micrometer `MeterRegistry` with DSE service level objectives (SLOs), so that latency
distributions are reported in fixed buckets. It complements the EDC
[Micrometer Extension](https://github.com/eclipse-edc/Connector/tree/main/extensions/common/metrics/micrometer-core),
which collects metrics from the host, the JVM and the frameworks used by EDC (OkHttp, Jetty, Jersey,
`ExecutorService`).

## Usage

Class: `org.eclipse.edc.metrics.micrometer.CustomMicrometerExtension` ("Custom Micrometer Service"). In
`initialize()` it adds a `MeterFilter` to the injected `MeterRegistry`. The filter merges the SLOs into the
`DistributionStatisticConfig` of every meter and does not accept or deny any meter (`NEUTRAL`).

The bucket boundaries are the constant `SERVICE_LEVEL_OBJECTIVES` in the extension class, converted to
nanoseconds:

- 5 milliseconds
- 25 milliseconds
- 50 milliseconds
- 1 second

To change the buckets, edit that constant. They are not configurable at runtime.

## Configuration

No `@Setting` in this module.

## Tests

No tests.

## References

- Domain README: [common](../../README.md).
