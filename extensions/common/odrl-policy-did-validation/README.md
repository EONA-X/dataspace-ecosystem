# ODRL Policy DID Validation

## Purpose

Rejects a contract request whose offer `assigner` is not a DID. The management API then answers with a
validation error instead of starting a negotiation with a malformed counter-party identity.

## Usage

Extension: `org.eclipse.dse.iam.validation.OdrlPolicyDidValidationExtension` ("ODRL Policy DID
Validator"). In `initialize()` it registers a validator for `ContractRequest.CONTRACT_REQUEST_TYPE` in
`JsonObjectValidatorRegistry`. Only the control-plane base depends on this module.

The registered validator checks, in this order:

- `counterPartyAddress` and `protocol` are mandatory values.
- `policy` is a mandatory object with a non-blank `@id` and type `Offer`.
- `assigner` is a mandatory object with a non-blank `@id` that matches the DID pattern.
- `target` is a mandatory object with a non-blank `@id`.

The DID pattern is `^did:[a-z0-9]+:[^:]+.*$` (`OdrlPolicyDidValidator.java`). A null or blank value passes
this validator and is rejected by the mandatory check instead.

This validator combines with the upstream one, it does not replace it. Upstream
`JsonObjectValidatorRegistryImpl` (`core/common/runtime-core`) keeps a set of validators per type and
merges their results, so the upstream `ContractRequestValidator` (registered by
`ContractNegotiationApiExtension`) still runs, and a request must pass both.

## Configuration

No `@Setting` in this module.

## Tests

`src/test/java/org/eclipse/dse/iam/validation/OdrlPolicyDidValidatorTest.java`. Run with
`./gradlew :extensions:common:odrl-policy-did-validation:test`.

## References

- Domain README: [common](../README.md), section "ODRL policy evaluation with DID validation".
- [ODRL cheat sheet](../../../docs/reference/odrl-cheat-sheet.md)
