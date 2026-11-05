# Identity Hub IATP

## Purpose

Maps Eona-X credential-type scopes to a credential query criterion, so the identity hub selects the credentials to
present for an IATP request.

## Usage

`IdentityHubIatpExtension` (extension name `Eona-X IATP`, registered through `META-INF/services`) has a `@Provider`
method returning a `ScopeToCriterionTransformer`, implemented by `DseScopeToCriterionTransformer`. It replaces the
identity hub's default transformer. The extension injects a `WebService` that it does not use. The module depends on
`:spi:common-spi` for `CoreConstants`. It is on the runtime classpath through
[`identity-hub-base`](../../../launchers/identity-hub/identity-hub-base/README.md) and
`federated-catalog-filter-base`.

## Configuration

No `@Setting` in this module. The alias a runtime emits is chosen separately by the `dse.dcp.scope.alias` setting (see
[`extensions/common/policies`](../../common/policies/README.md)).

## Behavior

A requested scope has the form `<alias>:<credentialType>:<operation>`, split on `:` into exactly three tokens.

1. The alias must equal, ignoring case, one of the `VcTypeScopeAlias` enum values (`VcTypeScopeAlias.find`, in
   `spi/common-spi/src/main/java/org/eclipse/edc/spi/core/`):
   - `org.eclipse.dse.vc.type` (Eona-X legacy alias);
   - `org.eclipse.dspace.dcp.vc.type` (DCP 1.0 standard, mds-edc 2.6.2, IdentityHub 0.18);
   - `org.eclipse.edc.vc.type` (IdentityHub 0.15 default).
2. The operation must be `read`, `*` or `all`.
3. The result is the criterion `verifiableCredential.credential.type contains <credentialType>`. Every VC carries the
   `VerifiableCredential` type, so `<alias>:VerifiableCredential:read` selects every VC of the holder.

Invalid scopes (null, wrong token count, unknown alias, unknown operation) yield a failure result, not an exception. The
upstream identity hub rejects the whole presentation query as soon as one scope fails to transform, so an unknown alias
fails the exchange, not just that scope.
Source: `src/main/java/org/eclipse/dse/identityhub/DseScopeToCriterionTransformer.java`.

Accepting three aliases lets Eona-X identity hubs answer DCP-1.0-compliant counterparts (eona-x/backlog#1037).

## Tests

`DseScopeToCriterionTransformerTest` (`src/test/java/org/eclipse/dse/identityhub/`) covers the three accepted aliases,
every supported operation (`read`, `*`, `all`) on each of them, their case-insensitivity, the rejection of an unknown
alias, and the `tokenize()` error branches (null scope, wrong token count, unsupported operation). It also holds the
emitter/receiver contract test: every scope `CoreConstants.readAllCredentialsScopes` can emit, for every
`VcTypeScopeAlias`, is accepted. Emitter (common-spi) and receiver (this module) live in separate modules, so an alias
added on one side only would otherwise go unnoticed.
Run: `./gradlew :extensions:identity-hub:identity-hub-iatp:test`.

## References

- Domain README: [Identity Hub](../README.md)
