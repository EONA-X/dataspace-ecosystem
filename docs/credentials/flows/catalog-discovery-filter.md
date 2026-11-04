# Flow: federated catalog filtering

Part of the [credentials domain](../README.md).

The authority runs a catalog filter that returns, for one participant, only the catalog offers that participant's
VCs satisfy. Policies using `eox-policy:RestrictedDiscoveryClaim` and `eox-policy:Membership` are evaluated here, in
the catalog discovery policy context.

## Components

| Side | Class | Role |
|------|-------|------|
| Participant control plane | `CatalogFilteringController` (`extensions/control-plane/control-plane-federated-catalog-filter`) | `GET /catalog/participantCatalog`: builds a token, calls the authority filter |
| Participant control plane | `AuthorityCatalogDidResolver` | Resolves the catalog filter URL from `dse.authority.did` |
| Authority | `VcCatalogFilterController` (`extensions/federated-catalog/filter`) | `POST /filter` on the `catalog` web context |
| Authority | `IdentityServiceValidator` | Validates the token and returns the `ClaimToken` with the `vc` claim |
| Authority | `FederatedCatalogService` | Fetches the federated catalog and filters it |
| Authority | `AuthorityCatalogFilterDidResolver` | Resolves the catalog URL from `dse.authority.did` |
| Both | `CatalogDiscoveryPolicyContext` (`extensions/common/policies`) | Policy context of the `catalog.discovery` scope, carries the caller's VCs |

## Sequence

```mermaid
sequenceDiagram
    participant CP as Participant control plane
    participant F as Authority catalog filter
    participant FC as Authority federated catalog

    CP->>CP: resolve catalog filter URL (dse.authority.did)
    CP->>CP: identityService.obtainClientCredentials(scope = org.eclipse.dse.vc.type:VerifiableCredential:read, aud = authority DID)
    CP->>F: POST /filter  FilterRequest(token, own DID)
    F->>F: IdentityServiceValidator.validate(token) -> ClaimToken (vc claim)
    F->>F: createContext: ParticipantAgent(vc) -> CatalogDiscoveryPolicyContext
    F->>FC: POST catalog URL (resolved from dse.authority.did)
    FC-->>F: JSON array of catalogs
    F->>F: JSON-LD expand + transform to Catalog
    F->>F: filterCatalog (see rules below)
    F-->>CP: 200 + filtered catalogs, or 204 when empty
```

## Filtering rules

From `extensions/federated-catalog/filter/src/main/java/org/eclipse/edc/util/FederatedCatalogService.java`:

1. **Self view.** When a catalog's `participantId` equals the `credentialSubject.id` of the caller's
   `MembershipCredential`, the catalog is returned unfiltered. The id comes from the verified VC, not from the
   request. A caller without a `MembershipCredential` never gets the self view.
2. **Dataset without offers.** Kept.
3. **Per offer.** Each offer policy is evaluated with `policyEngine.evaluate(policy, CatalogDiscoveryPolicyContext)`.
   - All offers pass: dataset kept as is.
   - Some offers pass: dataset kept with only the passing offers.
   - No offer passes: dataset removed.

Each evaluation first runs `NonFullMemberDefaultDenyValidator` (see the
[domain README](../README.md#credential-checks-during-policy-evaluation)). A participant without a
`MembershipCredential` therefore sees no dataset that has an offer.

Example, participant with `DomainCredential.domain = "route"` and `membershipType = "FullMember"`, one offer per
dataset:

| Offer constraint | Dataset visible |
|------------------|-----------------|
| none | yes |
| `RestrictedDiscoveryClaim.$.DomainCredential.domain` `EQ` `route` | yes |
| `RestrictedDiscoveryClaim.$.DomainCredential.domain` `EQ` `travel` | no |
| `RestrictedDiscoveryClaim.$.DomainCredential.domain` `IN` `['route','travel']` | yes |
| `GenericClaim.$.DomainCredential.domain` `EQ` `travel` | yes: `GenericClaim` is not bound to `catalog.discovery`, so it is not evaluated here |

## Responses

| Case | Status | Source |
|------|--------|--------|
| Missing request or token | `400` | `VcCatalogFilterController.filter` |
| At least one catalog after filtering | `200` with a JSON array | `VcCatalogFilterController.filter` |
| Token invalid (`IdentityServiceValidator.validate` returns no content) or no catalog left | `204` | `VcCatalogFilterController.filter` |
| Any exception (URL resolution, catalog fetch) | `500` | `VcCatalogFilterController.filter` |

The participant-side `CatalogFilteringController` returns the authority's body with `200` when it is not empty,
and `500` otherwise.
