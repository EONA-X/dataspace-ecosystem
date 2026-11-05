# Federated Catalog Filter

Authority-side catalog filter: verifies a participant's credentials, then returns the federated catalog restricted to what that participant may discover.

## How It Works

`VcCatalogFilterExtension` registers `VcCatalogFilterController` on its own `catalog` API context (`web.http.catalog.port` / `web.http.catalog.path`), with the JSON-LD object mapper and interceptor of the `CATALOG_FILTER_API` scope.

`POST /filter` with a `FilterRequest(tokenRepresentation, did)` body:

1. `IdentityServiceValidator` calls `IdentityService.verifyJwtToken` with a `VerificationContext` holding the `discoverability:use` action and the scope `<alias>:VerifiableCredential:read` (`CoreConstants.readAllCredentialsScopes`, `<alias>` = `dse.dcp.scope.alias`). This is the scope requested from the participant's identity hub. A failed verification is logged and leads to `204`.
2. `FederatedCatalogService` resolves `dse.authority.did`, reads the endpoint of the DID document service of type `FederatedCatalogService`, and POSTs to it to fetch the federated catalog.
3. It evaluates each dataset offer against the participant's VCs in a `CatalogDiscoveryPolicyContext`. A dataset keeps only its passing offers and is dropped when none passes. A catalog published by the caller itself (same DID as the subject of the caller's `MembershipCredential`) is returned unfiltered.
4. The filtered catalogs are returned as a JSON-LD array with `200`, or `204` when nothing is left. A missing body or token gives `400`, an unexpected error `500`.

## Configuration

| Key | Required | Default | Description |
|-----|----------|---------|-------------|
| `dse.authority.did` | yes | none | DID of the authority, resolved to find its `FederatedCatalogService` endpoint. |
| `dse.dcp.scope.alias` | no | `org.eclipse.dse.vc.type` | VC-type scope alias requested from the participant's identity hub when validating a filter request. |
| `web.http.catalog.port` | no | `8383` | Port of the `catalog` API context. |
| `web.http.catalog.path` | no | `/api/catalogfilter` | Path of the `catalog` API context. |

`VcCatalogFilterController` also reads `edc.participant.id` through `context.getSetting` (not a `@Setting`; default `anonymous`) and passes it to `verifyJwtToken`.

`dse.dcp.scope.alias`: switch it to `org.eclipse.dspace.dcp.vc.type` only once every EONA-X identity hub accepts that alias, and together with the participants' control planes, which grant the scope with their own `dse.dcp.scope.alias`. The granted and requested scopes must carry the same alias. A value outside `VcTypeScopeAlias` fails the runtime at startup. See `extensions/common/policies/README.md` for the full rules.

## Wiring / Deployment

```kotlin
// launchers/federated-catalog-filter/federated-catalog-filter-base/build.gradle.kts
runtimeOnly(project(":extensions:federated-catalog:filter"))
```

## Testing

- `VcCatalogFilterControllerTest` covers the invalid-token path (`204`, catalog service never called).
- `FederatedCatalogFilterServiceTest` covers the policy-based visibility of datasets, the offer-level filtering, the self-view bypass and the empty federated catalog, with the default alias.
- `IdentityServiceValidatorTest` captures the `VerificationContext` passed to `verifyJwtToken` and asserts its scopes are exactly `<alias>:VerifiableCredential:read` for every `VcTypeScopeAlias`; a failed verification returns `null` and logs a warning.
- `VcCatalogFilterExtensionTest` builds the extension through the EDC injector: with the DCP alias the controller is registered; an empty or unknown `dse.dcp.scope.alias` makes `initialize` throw an `EdcException` before anything is registered.
