# Membership Attestation API

## Purpose

REST API on the issuer admin context to manage `MembershipAttestation` records, an in-memory default
`MembershipAttestationStore`, and a `CredentialStore` wrapper that skips credentials without raw VC.

## Usage

Extensions (listed in `META-INF/services/org.eclipse.edc.spi.system.ServiceExtension`):

- `IssuerServiceCoreExtension` ("Issuer Service Core"): registers `MembershipAttestationApiController` on the
  `ISSUERADMIN` web context.
- `IssuerServiceDefaultServicesExtension` ("Issuer Service Default Services"): provides
  `InMemoryMembershipAttestationStore` with `@Provider(isDefault = true)`; the SQL module overrides it.
- `FilteredCredentialStoreExtension` ("FilteredCredentialStore"): provides a `FilteringCredentialStore` wrapping the
  injected `CredentialStore`, with `@Provider(isDefault = false)`.

Controller base path: `{Versions.UNSTABLE}/participants/{participantContextId}/attestation-membership`, where
`Versions.UNSTABLE` is `/v1alpha` (IdentityHub `issuer-admin-api-configuration`)
(`MembershipAttestationApiController`, contract in `MembershipAttestationAdminApi`, body
`MembershipAttestationDto(id, name, holderId, membershipType, groups)`).

Dependency versions: `build.gradle.kts` pins four EDC artifacts at `0.13.0` by literal coordinate
(`org.eclipse.edc:identity-hub-credentials-store-sql`, `org.eclipse.edc:sql-lib`,
`org.eclipse.edc:issuerservice-issuance-spi`, `org.eclipse.edc:issuance-process-store-sql`), while every other EDC
dependency comes from the version catalog at `0.15.0` (`gradle/libs.versions.toml`). On the launcher runtime
classpath, Gradle conflict resolution (highest version) upgrades all four to `0.15.0`
(`./gradlew :launchers:issuer-service:issuer-service-postgresql-hashicorpvault:dependencies --configuration
runtimeClasspath` shows `0.13.0 -> 0.15.0`), so the `0.13.0` pins have no effect at runtime.

| Operation | Result |
|-----------|--------|
| `POST` | Creates, returns 201 with the id |
| `PUT` | Updates |
| `DELETE /{id}` | Deletes |
| `POST /request` | Queries with a `QuerySpec` (null spec means an empty spec) |

## Configuration

No `@Setting` in this module.

## Behavior

- `membershipStartDate` is set to `Instant.now()` on every `POST` and `PUT`; the DTO has no such field.
- `groups` defaults to an empty list when absent.
- `participantContextId` is accepted in the path and not used.
- `FilteringCredentialStore.create` returns success without persisting when `rawVc` is null or empty; every other
  operation delegates. It is the active `CredentialStore` at runtime: see
  [the issuer-service domain README](../README.md), section "Other points".

## Tests

`src/test`: `MembershipAttestationApiControllerTest`, `MembershipAttestationApiStoreIntegrationTest` (controller with the
in-memory store), `InMemoryMembershipAttestationStoreTest`. Run:
`./gradlew :extensions:issuer-service:membership-attestation-api:test`.

## References

- Domain README: [issuer-service](../README.md)
- SPI: [issuer-service-spi](../../../spi/issuer-service-spi/README.md)
- SQL store: [membership-attestation-store-sql](../membership-attestation-store-sql/README.md)
