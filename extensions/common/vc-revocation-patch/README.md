# VC Revocation Patch

## Purpose

Disables Verifiable Credential revocation checks. The comment in the source says the EDC revocation
service is not stable, so this extension bypasses it.

Warning: with this module on the classpath, a revoked credential is still accepted.

## Usage

Class: `org.eclipse.dse.common.vc.RevocationServicePatchExtension` ("Revocation Service Patch"). It
has no `@Extension` annotation and is loaded through
`META-INF/services/org.eclipse.edc.spi.system.ServiceExtension`.

In `start()` it registers a no-op `RevocationListService` in `RevocationServiceRegistry` for two status
types, `StatusList2021Status` and `BitstringStatusListStatus`:

- `checkValidity` always returns success.
- `getStatusPurpose` returns a successful `null`.

Present in the control-plane, identity-hub, issuer-service, federated-catalog(-filter), telemetry-agent
and telemetry-service bases. To turn revocation checking back on, remove the dependency from the
launcher `build.gradle.kts`.

## Configuration

No `@Setting` in this module.

## Tests

No tests.

## References

- Domain README: [common](../README.md), section "Operations".
- The patch has no per-environment switch: every environment running an image built from these bases skips
  revocation checks.
