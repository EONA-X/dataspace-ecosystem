# Issuer Service Base

## Purpose

Runtime dependency set of the issuer service with in-memory attestation stores. Not published
(`edcBuild { publish.set(false) }`) and has no main class; it is consumed by the PostgreSQL launcher.

## Usage

`build.gradle.kts` adds at runtime: `vc-revocation-patch`, `participant-context-single-vault-seed`,
`membership-attestation-api`, `domain-attestation-api`, `libs.edc.issuerservice.db.attestations`,
`libs.edc.issuerservice.bom` (excluding `issuer-admin-api-authentication` and `identityhub-api-authorization`) and
`libs.bundles.connector`.

## Configuration

No `@Setting` in this module. Runtime settings come from the included extensions; see the
[domain README](../../../extensions/issuer-service/README.md).

## Tests

No tests.

## References

- Domain README: [issuer-service](../../../extensions/issuer-service/README.md)
- Launcher with PostgreSQL: [issuer-service-postgresql-hashicorpvault](../issuer-service-postgresql-hashicorpvault/README.md)
