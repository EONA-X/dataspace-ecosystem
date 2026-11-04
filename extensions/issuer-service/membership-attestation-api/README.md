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

Controller base path: `{Versions.UNSTABLE}/participants/{participantContextId}/attestation-membership`
(`MembershipAttestationApiController`, contract in `MembershipAttestationAdminApi`, body
`MembershipAttestationDto(id, name, holderId, membershipType, groups)`).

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
  operation delegates. Whether it is the active `CredentialStore` at runtime: `TODO: confirm`.

## Tests

`src/test`: `MembershipAttestationApiControllerTest`, `MembershipAttestationApiStoreIntegrationTest` (controller with the
in-memory store), `InMemoryMembershipAttestationStoreTest`. Run:
`./gradlew :extensions:issuer-service:membership-attestation-api:test`.

## References

- Domain README: [issuer-service](../README.md)
- SPI: [issuer-service-spi](../../../spi/issuer-service-spi/README.md)
- SQL store: [membership-attestation-store-sql](../membership-attestation-store-sql/README.md)
