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

Controller base path: `{Versions.UNSTABLE}/participants/{participantContextId}/attestation-domain`, where
`Versions.UNSTABLE` is `/v1alpha` (`Versions.java` in IdentityHub `issuer-admin-api-configuration`)
(`DomainAttestationApiController`, contract in `DomainAttestationAdminApi`, body `DomainAttestationDto(id, holderId, domain)`).

| Operation | Result |
|-----------|--------|
| `POST` | Creates, returns 201 with the DTO id (see Behavior) |
| `PUT` | Updates |
| `DELETE /{id}` | Deletes |
| `POST /request` | Queries with a `QuerySpec` |

## Configuration

| Property | Default | Description | Source file |
|----------|---------|-------------|-------------|
| `authorized.domain.issuance` | none (`required = false`) | The single domain this issuer may attest | `src/main/java/org/eclipse/edc/issuerservice/DomainIssuerServiceCoreExtension.java` |

## Behavior

- `POST` and `PUT` throw `NotAuthorizedException` ("... domain is not authorized to be issued") when
  `authorized.domain.issuance` is empty or differs from the DTO `domain`. EDC maps `NotAuthorizedException` to HTTP
  `403` (`EdcApiExceptionMapper` in Connector `jersey-core`).
- `participantContextId` is accepted in the path and not used.
- `POST` returns the DTO id, but neither store keeps it. `InMemoryDomainAttestationStore.save` stores a random UUID,
  and the SQL store lets the database generate `id` with `gen_random_uuid()`. Do not rely on the returned id with
  either store; query with `POST /request` to read the stored id.
- `resources/openapi/yaml/issuer-admin-api/domain-attestation-api.yaml` documents `204` for `POST`, while
  `DomainAttestationAdminApi` declares `201` and the controller returns `201`. The YAML is stale; regenerate it.

## Tests

`src/test`: `DomainAttestationApiControllerTest`, `InMemoryDomainAttestationStoreTest`. Run:
`./gradlew :extensions:issuer-service:domain-attestation-api:test`.

## References

- Domain README: [issuer-service](../README.md)
- SPI: [issuer-service-spi](../../../spi/issuer-service-spi/README.md)
- SQL store: [domain-attestation-store-sql](../domain-attestation-store-sql/README.md)
