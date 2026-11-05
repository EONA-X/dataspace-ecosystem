# Control Plane Federated Catalog Filter

Participant-side entry point to the authority's filtered federated catalog: the participant control plane asks the authority catalog filter for the catalog entries its credentials allow it to discover.

## How It Works

`FederatedCatalogFilteringExtension` registers `CatalogFilteringController` on the `management` API context.

`GET /catalog/participantCatalog`:

1. `AuthorityCatalogDidResolver` resolves `dse.authority.did` and reads the endpoint of the DID document service of type `FederatedCatalogFilterService`. Resolution failure throws.
2. The controller obtains a self-issued token from `IdentityService.obtainClientCredentials`, with `iss`/`sub` = own participant id, `aud` = authority DID, a 1 hour expiry, and `scope` = `<alias>:VerifiableCredential:read` (`CoreConstants.readAllCredentialsScopes`, `<alias>` = `dse.dcp.scope.alias`). This scope grants the authority read access to every VC of the participant.
3. It POSTs a `FilterRequest(token, ownDid)` to the authority catalog filter (`extensions/federated-catalog/filter`) and returns its body with `200`. An empty answer, or a token that could not be obtained, gives `500`.

## Configuration

| Key | Required | Default | Description |
|-----|----------|---------|-------------|
| `dse.authority.did` | yes | none | DID of the authority, resolved to find its `FederatedCatalogFilterService` endpoint and used as token audience. |
| `dse.dcp.scope.alias` | no | `org.eclipse.dse.vc.type` | VC-type scope alias put in the token scope sent to the authority catalog filter. |

The extension also reads `edc.participant.id` through `context.getSetting` (not a `@Setting`; default `anonymous`) and uses it as the token issuer and subject.

`dse.dcp.scope.alias`: switch it to `org.eclipse.dspace.dcp.vc.type` only once every EONA-X identity hub accepts that alias, and together with the authority catalog filter, which requests the scope with its own `dse.dcp.scope.alias`. The granted and requested scopes must carry the same alias. A value outside `VcTypeScopeAlias` fails the runtime at startup. See `extensions/common/policies/README.md` for the full rules.

## Wiring / Deployment

```kotlin
// launchers/control-plane/control-plane-base/build.gradle.kts
runtimeOnly(project(":extensions:control-plane:control-plane-federated-catalog-filter"))
```

## Testing

- `CatalogFilteringControllerTest` covers the authority URL resolution failure, the token failure and empty-answer `500` paths, the token claims (exact `scope` value for every `VcTypeScopeAlias`), and the POST to the authority catalog filter (MockServer).
- `FederatedCatalogFilteringExtensionTest` builds the extension through the EDC injector: with the DCP alias the controller is registered on the management context; an empty or unknown `dse.dcp.scope.alias` makes `initialize` throw an `EdcException` before anything is registered.
