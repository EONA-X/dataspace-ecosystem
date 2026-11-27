# Noop Discovery Service

## Purpose

Provides a `DiscoveryService` for runtimes that have none. Since EDC 0.18 the DCP core requires one, and only the
control plane brought it: without this module the telemetry agent does not boot.

## Usage

Extension class: `org.eclipse.dse.common.discovery.NoopDiscoveryServiceExtension` ("Noop Discovery Service"),
loaded through its `META-INF/services` entry. It provides `DiscoveryService` with `@Provider(isDefault = true)`: a
runtime that also has a non-default provider (the control plane) uses that one.

On the runtime classpath through `launchers/telemetry-agent/telemetry-agent-base` (`runtimeOnly`).

## Configuration

No `@Setting` in this module.

## Behavior

- `discover(...)` always fails with `ServiceResult.unexpected("Counter-party discovery is not available in this
  runtime")`: a caller gets an error, not an empty match.
- `registerResolver(...)` accepts the resolver and keeps nothing.

## Tests

`src/test/java/org/eclipse/dse/common/discovery/NoopDiscoveryServiceExtensionTest.java`. Run with
`./gradlew :extensions:common:noop-discovery-service:test`.

## References

- Domain README: [common](../README.md).
- eona-x/backlog#1228 (EDC 0.18 step).
