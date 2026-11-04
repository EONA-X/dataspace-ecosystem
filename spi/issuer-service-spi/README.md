# Issuer Service SPI

## Purpose

Defines the attestation records and store interfaces shared by the issuer-service API and SQL modules. It holds no
extension and no logic.

## Usage

Package `org.eclipse.dse.spi.issuerservice`:

| Type | Content |
|------|---------|
| `DomainAttestation` | Record `(id, holderId, domain)` |
| `MembershipAttestation` | Record `(id, holderId, name, membershipType, membershipStartDate, groups)`; `membershipStartDate` is an `Instant`, `groups` a `List<String>` |
| `DomainAttestationStore` | `query(QuerySpec)`, `findById`, `save`, `update`, `deleteById`; message constants `ATTESTATION_NOT_FOUND`, `ATTESTATION_ALREADY_EXISTS` |
| `MembershipAttestationStore` | Same operations; constants `MEMBERSHIP_ATTESTATION_NOT_FOUND`, `MEMBERSHIP_ATTESTATION_ALREADY_EXISTS` |

Implementations: in-memory stores in the two `-api` modules, PostgreSQL stores in the two `-store-sql` modules.

## Configuration

No `@Setting` in this module.

## Tests

`src/testFixtures` provides `DomainAttestationStoreTestBase` and `MembershipAttestationStoreTestBase`, extended by the
store tests of the `-api` and `-store-sql` modules. No tests of its own.

## References

- Domain README: [issuer-service](../../extensions/issuer-service/README.md)
