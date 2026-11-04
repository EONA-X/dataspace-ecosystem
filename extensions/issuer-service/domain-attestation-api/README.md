# Domain Attestation API

## Purpose

REST API on the issuer admin context to manage `DomainAttestation` records, restricted to one authorized domain, plus an
in-memory default `DomainAttestationStore`.

## Usage

Extensions (listed in `META-INF/services/org.eclipse.edc.spi.system.ServiceExtension`):

- `DomainIssuerServiceCoreExtension` ("Issuer Service Core"): registers `DomainAttestationApiController` on the
  `ISSUERADMIN` web context.
- `DomainIssuerServiceDefaultServicesExtension` ("Domain Issuer Service Default Services"): provides
  `InMemoryDomainAttestationStore` with `@Provider(isDefault = true)`; the SQL module overrides it.

Controller base path: `{Versions.UNSTABLE}/participants/{participantContextId}/attestation-domain`
(`DomainAttestationApiController`, contract in `DomainAttestationAdminApi`, body `DomainAttestationDto(id, holderId, domain)`).

| Operation | Result |
|-----------|--------|
| `POST` | Creates, returns 201 with the id |
| `PUT` | Updates |
| `DELETE /{id}` | Deletes |
| `POST /request` | Queries with a `QuerySpec` |

## Configuration

| Property | Default | Description | Source file |
|----------|---------|-------------|-------------|
| `authorized.domain.issuance` | none (`required = false`) | The single domain this issuer may attest | `src/main/java/org/eclipse/edc/issuerservice/DomainIssuerServiceCoreExtension.java` |

## Behavior

- `POST` and `PUT` throw `NotAuthorizedException` ("... domain is not authorized to be issued") when
  `authorized.domain.issuance` is empty or differs from the DTO `domain`. HTTP status mapping: `TODO: confirm` (upstream EDC).
- `participantContextId` is accepted in the path and not used.
- `InMemoryDomainAttestationStore.save` ignores the given id and stores a random UUID, while the controller returns the
  DTO id. Do not rely on the returned id with the in-memory store.

## Tests

`src/test`: `DomainAttestationApiControllerTest`, `InMemoryDomainAttestationStoreTest`. Run:
`./gradlew :extensions:issuer-service:domain-attestation-api:test`.

## References

- Domain README: [issuer-service](../README.md)
- SPI: [issuer-service-spi](../../../spi/issuer-service-spi/README.md)
- SQL store: [domain-attestation-store-sql](../domain-attestation-store-sql/README.md)
