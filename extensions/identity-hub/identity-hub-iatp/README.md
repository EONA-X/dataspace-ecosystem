# Identity Hub IATP

## Purpose

Maps Eona-X credential-type scopes to a credential query criterion, so the identity hub selects the credentials to
present for an IATP request.

## Usage

`IdentityHubIatpExtension` (extension name `Eona-X IATP`, registered through `META-INF/services`) has a `@Provider`
method returning a `ScopeToCriterionTransformer`, implemented by `DseScopeToCriterionTransformer`. The extension injects
a `WebService` that it does not use. The module depends on `:spi:common-spi` for `CoreConstants`. It is on the runtime
classpath through [`identity-hub-base`](../../../launchers/identity-hub/identity-hub-base/README.md).

## Configuration

No `@Setting` in this module.

## Behavior

A requested scope has the form `<alias>:<credentialType>:<operation>`, split on `:` into exactly three tokens.

1. The alias must equal, ignoring case, `org.eclipse.dse.vc.type` (`CoreConstants.DSE_VC_TYPE_SCOPE_ALIAS` in
   `spi/common-spi/src/main/java/org/eclipse/edc/spi/core/CoreConstants.java`).
2. The operation must be `read`, `*` or `all`.
3. The result is the criterion `verifiableCredential.credential.type contains <credentialType>`.

Invalid scopes (null, wrong token count, wrong alias, unknown operation) yield a failure result, not an exception.
Source: `src/main/java/org/eclipse/dse/identityhub/DseScopeToCriterionTransformer.java`.

## Tests

`DseScopeToCriterionTransformerTest` (`src/test/java/org/eclipse/dse/identityhub/`). Run:
`./gradlew :extensions:identity-hub:identity-hub-iatp:test`.

## References

- Domain README: [Identity Hub](../README.md)
