# Credentials

## Purpose

The credentials domain covers the two dataspace-specific verifiable credentials (VCs), `MembershipCredential` and
`DomainCredential`: how an issuer operator records attestations, how the issuer service turns them into VCs, and
where the policy engine checks those VCs.

Users:

- Issuer operators, who create membership and domain attestations through the issuer admin API.
- Data providers, who write ODRL policies that require a credential or a credential claim.
- Participants, whose control plane presents their VCs during catalog discovery, contract negotiation and transfer.

| Credential | Attestation record | Typical use in policies |
|------------|--------------------|-------------------------|
| `MembershipCredential` | `MembershipAttestation(id, holderId, name, membershipType, membershipStartDate, groups)` | Is the participant a member, which `membershipType`, which `groups` |
| `DomainCredential` | `DomainAttestation(id, holderId, domain)` | Does the participant belong to a business domain (for example `route`) |

Source: `spi/issuer-service-spi/src/main/java/org/eclipse/dse/spi/issuerservice/MembershipAttestation.java`,
`spi/issuer-service-spi/src/main/java/org/eclipse/dse/spi/issuerservice/DomainAttestation.java`.

## Architecture and modules

| Module | Role | Launcher |
|--------|------|----------|
| [`spi/issuer-service-spi`](../../spi/issuer-service-spi/README.md) | Attestation records and store interfaces | Issuer service |
| [`extensions/issuer-service/membership-attestation-api`](../../extensions/issuer-service/membership-attestation-api/README.md) | Membership attestation REST API, in-memory default store | `launchers/issuer-service/issuer-service-base` |
| [`extensions/issuer-service/membership-attestation-store-sql`](../../extensions/issuer-service/membership-attestation-store-sql/README.md) | PostgreSQL store for `membership_attestation` | `launchers/issuer-service/issuer-service-postgresql-hashicorpvault` |
| [`extensions/issuer-service/domain-attestation-api`](../../extensions/issuer-service/domain-attestation-api/README.md) | Domain attestation REST API, `authorized.domain.issuance` check, in-memory default store | `launchers/issuer-service/issuer-service-base` |
| [`extensions/issuer-service/domain-attestation-store-sql`](../../extensions/issuer-service/domain-attestation-store-sql/README.md) | PostgreSQL store for `domain_attestation` | `launchers/issuer-service/issuer-service-postgresql-hashicorpvault` |
| [`extensions/issuer-service/issuer-service-migration`](../../extensions/issuer-service/issuer-service-migration/README.md) | Flyway migrations, including both attestation tables | Issuer service |
| [`extensions/common/policies`](../../extensions/common/policies/README.md) | Constraint functions that read the VCs, default-deny pre-validator, scope patch | Control plane, federated catalog, federated catalog filter, telemetry agent, telemetry service |
| `extensions/federated-catalog/filter` | Authority-side catalog filter: evaluates offers against the caller's VCs | `launchers/federated-catalog-filter/federated-catalog-filter-base` |
| `extensions/control-plane/control-plane-federated-catalog-filter` | Participant-side client of the catalog filter | `launchers/control-plane/control-plane-base` |
| `spi/federated-catalog-filter-spi` | `FilterRequest` and `FilterConstants`; an `api` dependency of `control-plane-federated-catalog-filter` and `extensions/common/policies` (the filter gets it through `policies`) | Control plane, federated catalog filter |

Domain README of the issuer modules: [extensions/issuer-service/README.md](../../extensions/issuer-service/README.md).
`extensions/federated-catalog/filter`, `extensions/control-plane/control-plane-federated-catalog-filter` and
`spi/federated-catalog-filter-spi` have no README yet. The catalog filter runtimes are in
`launchers/federated-catalog-filter` (`federated-catalog-filter-base`, `federated-catalog-filter-postgresql-hashicorpvault`).

The issuer service does not issue a VC from the REST call. The REST API only writes an attestation row. The issuance
engine reads that row later, when the holder requests the credential. See
[Attestation and issuance](flows/attestation-issuance.md).

Migrations: [issuer-service-migration](../../extensions/issuer-service/issuer-service-migration/README.md).

## Configuration

| Property | Default | Description | Source file |
|----------|---------|-------------|-------------|
| `authorized.domain.issuance` | none (`required = false`) | The single domain this issuer may attest. Create and update calls are rejected when it is empty or differs from the request's `domain`. Read at startup. | `extensions/issuer-service/domain-attestation-api/src/main/java/org/eclipse/edc/issuerservice/DomainIssuerServiceCoreExtension.java` |
| `edc.sql.store.domain.datasource` | `DataSourceRegistry.DEFAULT_DATASOURCE` | Datasource of the SQL domain attestation store | `extensions/issuer-service/domain-attestation-store-sql/src/main/java/org/eclipse/dse/issuerservice/store/sql/SqlDomainAttestationStoreExtension.java` |
| `edc.sql.store.membership.datasource` | `DataSourceRegistry.DEFAULT_DATASOURCE` | Datasource of the SQL membership attestation store | `extensions/issuer-service/membership-attestation-store-sql/src/main/java/org/eclipse/dse/issuerservice/store/sql/SqlMembershipAttestationStoreExtension.java` |
| `dse.authority.did` | none (required) | Authority DID, resolved to a URL through a DID document service entry. The participant side (`AuthorityCatalogDidResolver`) reads service type `FederatedCatalogFilterService`, the catalog filter URL. The authority side (`AuthorityCatalogFilterDidResolver`) reads service type `FederatedCatalogService`, the federated catalog URL. | `extensions/federated-catalog/filter/src/main/java/org/eclipse/edc/VcCatalogFilterExtension.java`, `extensions/control-plane/control-plane-federated-catalog-filter/src/main/java/org/eclipse/edc/dse/controlplane/catalog/FederatedCatalogFilteringExtension.java` |
| `web.http.catalog.port` | `8383` | Port of the catalog filter API context | `extensions/federated-catalog/filter/src/main/java/org/eclipse/edc/VcCatalogFilterExtension.java` |
| `web.http.catalog.path` | `/api/catalogfilter` | Path of the catalog filter API context | `extensions/federated-catalog/filter/src/main/java/org/eclipse/edc/VcCatalogFilterExtension.java` |

The attestation definitions point at datasources named `membership` and `domain` (see
[Attestation and issuance](flows/attestation-issuance.md)). `DatabaseAttestationSource` resolves them by name in the
`DataSourceRegistry`, so the issuer service must configure `edc.datasource.membership.*` and
`edc.datasource.domain.*`, pointing at the database that holds `membership_attestation` and `domain_attestation`.
The launchers carry no such configuration: it is set at deployment.

## Main flows

### Attestation and issuance

An operator writes an attestation through the issuer admin API. The holder later requests the VC, and the issuance
engine maps the attestation columns to `credentialSubject` claims. Details:
[flows/attestation-issuance.md](flows/attestation-issuance.md).

### Credential checks during policy evaluation

The policy terms below are defined in `extensions/common/policies/src/main/java/org/eclipse/dse/iam/policy/PolicyConstants.java`
and bound to scopes in `PolicyEvaluationExtension.registerBindings()`. Each term is accepted in two namespaces, the
stable `https://eona-x.eu/vocabulary/odrl-profile#` and the legacy `https://w3id.org/eonax/policy/`.

| Left operand | Checks | Bound scopes |
|--------------|--------|--------------|
| `eox-policy:Membership`, right operand `active` | The participant holds any `MembershipCredential`. No claim is read. | `CATALOG_SCOPE`, `NEGOTIATION_SCOPE`, `TRANSFER_SCOPE`, `CATALOG_DISCOVERY_SCOPE` |
| `eox-policy:GenericClaim.$.<CredentialType>.<path>` | A claim of the first VC of that type | `NEGOTIATION_SCOPE`, `TRANSFER_SCOPE` |
| `eox-policy:RestrictedDiscoveryClaim.$.<CredentialType>.<path>` | Same claim check, also applied by the catalog filter | `CATALOG_DISCOVERY_SCOPE`, `NEGOTIATION_SCOPE`, `TRANSFER_SCOPE` |

Operators for the two claim terms: `EQ`, `NEQ`, `IN`, `HAS_PART`, `IS_NONE_OF`
(`JsonPathCredentialConstraintFunction.java`, `CatalogDiscoveryConstraintFunction.java`).
`MembershipConstraintFunction` does not check the operator.

Examples:

```json
{"leftOperand": "eox-policy:RestrictedDiscoveryClaim.$.DomainCredential.domain", "operator": "odrl:eq", "rightOperand": "route"}
{"leftOperand": "eox-policy:GenericClaim.$.MembershipCredential.membership.membershipType", "operator": "odrl:eq", "rightOperand": "FullMember"}
```

Rule of thumb: use `RestrictedDiscoveryClaim` when participants without the claim must not see the dataset in the
federated catalog. Use `GenericClaim` when the dataset stays visible to everyone but only matching participants may
negotiate and transfer it.

Before the constraint functions run, `NonFullMemberDefaultDenyValidator` is a pre-validator on the catalog discovery,
contract negotiation and transfer process policy contexts (`PolicyEvaluationExtension.registerPreValidators()`). It
is not registered on the provider's own catalog context:

- No `MembershipCredential` presented: denied.
- `membership.membershipType` is `FullMember`: continues to normal evaluation.
- Any other membership type: denied, unless the policy has a top-level permission constraint
  `RestrictedDiscoveryClaim.$.MembershipCredential.membership.membershipType` `EQ` `External`
  (`MembershipTypes.EXTERNAL`).

`IatpPatchExtension` adds the scope `org.eclipse.dse.vc.type:VerifiableCredential:read` to every catalog,
negotiation, transfer, catalog discovery and telemetry presentation request, so the holder hands over all its VCs.

Function internals, namespaces and list-claim parsing:
[extensions/common/policies/README.md](../../extensions/common/policies/README.md).

### Federated catalog filtering

A participant's control plane asks the authority's catalog filter for the federated catalog. The filter evaluates
every offer against the participant's VCs and returns only the passing offers. Details:
[flows/catalog-discovery-filter.md](flows/catalog-discovery-filter.md).

## Operations

- Tables `membership_attestation` and `domain_attestation` are created by Flyway in
  `extensions/issuer-service/issuer-service-migration/src/main/resources/db/migration/issuer-service/V20260801.5__complete_0_14_0_baseline_legacy_tables.sql`.
  Before that migration they only came from `membership-attestation-schema.sql` and `domain-attestation-schema.sql`
  with `edc.sql.schema.autocreate=true`.
- Changing `authorized.domain.issuance` requires an issuer service restart.
- One issuer instance attests one domain (`authorized.domain.issuance` holds a single value). Several domains need
  several issuer instances, each with its own `authorized.domain.issuance`.
- A domain attestation create or update with a non-authorized domain throws `NotAuthorizedException`, which EDC maps
  to HTTP `403` (`EdcApiExceptionMapper` in Connector `jersey-core`).
- A participant that sees an empty federated catalog: check that it presents a `MembershipCredential` and that its
  `membershipType` is `FullMember` or explicitly allowed (see the default-deny rule above).

## References

- [extensions/common/policies/README.md](../../extensions/common/policies/README.md): constraint functions, namespaces, testing.
- [ODRL cheat sheet](../reference/odrl-cheat-sheet.md).
- [issuer-service-migration README](../../extensions/issuer-service/issuer-service-migration/README.md).
- System test provisioning of attestation and credential definitions:
  `system-tests/runner/src/testFixtures/java/org/eclipse/edc/test/system/AbstractAuthority.java`.
