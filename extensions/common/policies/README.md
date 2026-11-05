# DSE Policy Evaluation

## Purpose

EDC extension providing DSE-specific ODRL constraint functions (membership, generic VC claims, list-valued claims via `HAS_PART`) and the plumbing needed for those constraints to actually receive the Verifiable Credentials they evaluate, across contract negotiation, transfer, and the authority's federated catalog visibility filter.

## Table of Contents

- [Overview](#overview)
- [Problem it Solves](#problem-it-solves)
- [Namespaces](#namespaces)
- [How It Works](#how-it-works)
- [Architecture](#architecture)
- [Usage](#usage)
- [Declared terms (not evaluated)](#declared-terms-not-evaluated)
- [Error Reporting](#error-reporting)
- [Wiring / Deployment](#wiring--deployment)
- [Configuration](#configuration)
- [Tests](#tests)
- [Functional / Live Testing](#functional--live-testing)
- [References](#references)

## Overview

Eclipse EDC's ODRL policy engine ships generic operators (`EQ`, `HAS_PART`, ...) but no built-in notion of "does this participant hold a Verifiable Credential of type X with claim Y matching Z" — that has to be supplied as custom `AtomicConstraintRuleFunction`/`DynamicAtomicConstraintRuleFunction` implementations. This module supplies three such evaluated functions (membership check, arbitrary claim check, restricted catalog-discovery claim check), plus two declared-only functions (`acceptedTerms`, `elapsedTime`, see [Declared terms](#declared-terms-not-evaluated)), a `PolicyContext`/scope pair used by the authority's federated catalog to run the same evaluation *before* an offer is even published in the aggregated catalog, and a small patch to EDC's IATP/DCP scope derivation so the right credential types actually get requested from the holder's wallet.

## Problem it Solves

- Contract negotiation/transfer/catalog policies need to gate on VC content ("only a `FullMember`", "only a holder in group `EMDS`") — not expressible with stock ODRL operators alone.
- A dataspace-wide catalog (the authority's federated catalog) needs the *same* per-participant gating applied at discovery time, before negotiation is even attempted — so the same claim-matching logic needs to run against a different kind of context (no active negotiation/transfer, just a resolved `ClaimToken` for the requesting participant).
- EDC's IATP/DCP `RequestPolicyContext` scope derivation only requests VC types it can infer are referenced by policy content; DSE's constraints use custom namespaced left-operands (`eox-policy:GenericClaim...`) that upstream doesn't parse for scope inference, so without a patch the presentation request would never actually ask the holder for the credential the constraint needs to evaluate.
- A claim value isn't always a real `List` by the time it reaches evaluation (JSON-LD singleton-list compaction, or an upstream serialization bug, see [#595](https://gitlab.eona-x.org/eona-x/backlog/-/issues/595)) — `HAS_PART` has to work against both shapes without conflating a genuine single-value claim with a broken multi-value one.

## Namespaces

The `eox-policy` left operands are accepted under two namespaces, with the same functions, the same scope bindings and the same semantics:

| Namespace | Status | Constant (`CoreConstants`) |
|---|---|---|
| `https://eona-x.eu/vocabulary/odrl-profile#` | **stable** — the Eona-X ODRL profile namespace ([EONA-X/eona-vocabularies-reference#13](https://github.com/EONA-X/eona-vocabularies-reference/pull/13)); the `eox-policy` JSON-LD prefix expands to it | `DSE_POLICY_PROFILE_NS` |
| `https://w3id.org/eonax/policy/` | **legacy** — still carried by stored policy definitions and live contract agreements; migrated by [#995](https://gitlab.eona-x.org/eona-x/backlog/-/issues/995), dropped by [#996](https://gitlab.eona-x.org/eona-x/backlog/-/issues/996) | `DSE_POLICY_NS` |

`CoreConstants.DSE_POLICY_NAMESPACES` lists both (stable first). Profile releases are identified by their `owl:versionIRI` (`https://eona-x.eu/vocabulary/odrl-profile/v0.0.N#`), never by the namespace: the connector matches left-operand IRIs literally, so a namespace that moved with each release (or a `latest` alias) would silently change the meaning of stored policies.

So `https://eona-x.eu/vocabulary/odrl-profile#GenericClaim.$.DomainCredential.domain` and `https://w3id.org/eonax/policy/GenericClaim.$.DomainCredential.domain` are the same constraint. `PolicyConstants.termIris(term)` gives a term's IRIs; the claim-path functions strip whichever `<namespace><term>.$.` prefix the left operand was written with (`PolicyConstants.claimTermIri`), so the claim path is the same in both cases.

Only the stable namespace has a registered JSON-LD prefix. None is registered for the legacy one: stored policies hold expanded IRIs, and a client still writing legacy terms either sends its own `@context` (e.g. `"eox-policy": "https://w3id.org/eonax/policy/"`, as the Eona-X portal and the system tests do) or full IRIs — both keep working. A client that relied on the connector's default `eox-policy` prefix now writes stable-namespace IRIs, which are evaluated the same way. In compacted responses, legacy IRIs are no longer shortened to `eox-policy:...`.

Both namespaces must be bound: EDC's `ScopeFilter` drops a constraint whose left operand is not bound in the evaluated scope, i.e. an unbound restriction is **permitted**, and EDC's policy validation (run when a policy definition is created) rejects it with `leftOperand '...' is not bound to any scopes`.

## How It Works

Three constraint functions, all extending `AbstractDynamicCredentialConstraintFunction` (a thin base delegating to `CredentialsUtils` — the module's shared, static-method-only home for `getCredentialList` — reads the `"vc"` claim off the `ParticipantAgent`, i.e. the credentials already verified and attached earlier in the request pipeline — plus `parseListEncodedClaim`, `evaluateClaims`/`evaluateField`/`evaluateCollectionField`, `sanitizeClaims`, and `sanitizeLeftOperand`, used by the two claim-path-based functions below and, through `getCredentialList` and `evaluateClaims`, by `NonFullMemberDefaultDenyValidator`):

- **`MembershipConstraintFunction`** — left-operand `eox-policy:Membership`, right-operand must be the literal `"active"`; passes if the participant holds *any* `MembershipCredential`, regardless of claim content. The operator is not checked. Bound to all four scopes: `CATALOG_SCOPE`, `NEGOTIATION_SCOPE`, `TRANSFER_SCOPE`, `CATALOG_DISCOVERY_SCOPE`.
- **`JsonPathCredentialConstraintFunction`** — left-operand `eox-policy:GenericClaim.$.<CredentialType>.<dotted.claim.path>`; supports `EQ`/`NEQ`/`IN`/`HAS_PART`/`IS_NONE_OF` against the named claim inside that credential type's `credentialSubject`. Bound to `NEGOTIATION_SCOPE` and `TRANSFER_SCOPE` only. The function is also registered for the catalog and catalog-discovery contexts, but with no binding there `ScopeFilter` drops the constraint before it runs.
- **`CatalogDiscoveryConstraintFunction`** — same claim-evaluation logic as `JsonPathCredentialConstraintFunction`, shared via `CredentialsUtils` (see [Tests](#tests)), left-operand `eox-policy:RestrictedDiscoveryClaim.$.<CredentialType>.<path>`. Deliberately bound to `CATALOG_DISCOVERY_SCOPE`/`NEGOTIATION_SCOPE`/`TRANSFER_SCOPE` only, **not** `CATALOG_SCOPE` (see `registerBindings` in `PolicyEvaluationExtension`) — so the same policy used as both `accessPolicyId` and `contractPolicyId` still shows the offer in the provider's own raw catalog (constraint unbound there → dropped by `ScopeFilter` → unconditional permit), while the actual gating happens in the authority's federated-catalog-filter and again at negotiation/transfer.

For any claim value that is a `String`, `CredentialsUtils.evaluateClaims` (used by `JsonPathCredentialConstraintFunction`, `CatalogDiscoveryConstraintFunction`, and `NonFullMemberDefaultDenyValidator`) first tries `parseListEncodedClaim`: if the string looks like a serialized list (`{a,b}` — Postgres array literal — or `["a","b"]` — JSON array), it's parsed back into a `List<String>` and evaluated as a collection; otherwise it's evaluated as a scalar. A scalar claim under `HAS_PART` is treated as "does the singleton match" rather than rejected, since JSON-LD compaction legitimately collapses a real single-element list claim into a bare scalar before it ever reaches this code — a claim that lost its list-ness through a lower-level bug (e.g. a naive DB read of an array column, #595) looks identical by the time it gets here, which is exactly why `parseListEncodedClaim` exists as a second line of defense independent of whatever fixed the value at the source.

`IS_NONE_OF` (`odrl:isNoneOf`) is the deny-list counterpart of `IN` (`odrl:isPartOf`), and takes the same right-operand forms (a `List`, or an array string such as `['a','b']`). On a scalar claim it passes when the value is not in the list; on a list claim it passes when the two are disjoint (no value of the claim is in the list), e.g. `eox-policy:GenericClaim.$.MembershipCredential.groups` `odrl:isNoneOf` `['SANCTIONED']`. Like every other operator it fails closed: a missing credential or claim, or an empty right-operand list, does not satisfy the constraint.

**`NonFullMemberDefaultDenyValidator`** is a `PolicyValidatorRule<C>` (not a constraint function — pre-evaluation gate registered via `PolicyEngine.registerPreValidator`, since a constraint function only runs when a policy's leftOperand matches, and this needs to deny when a constraint is *absent*). It inverts the default outcome for non-`FullMember` participants: a dataset's policy implicitly allows any participant satisfying it unless this rule denies first. `membershipType == "FullMember"` → unaffected. `membershipType` absent from the `MembershipCredential`, or present and not `"FullMember"` → denied unless the dataset's policy declares a top-level `AtomicConstraint` `eox-policy:RestrictedDiscoveryClaim.$.MembershipCredential.membership.membershipType EQ "External"` (`MembershipTypes.EXTERNAL`; the right operand is compared with this constant, not with the participant's own `membershipType`, so this allow admits every non-`FullMember` type; a constraint nested in a `MultiplicityConstraint`, or using any other operator, doesn't count). The allow constraint is recognised in both namespaces. No `MembershipCredential` presented at all → hard-denied, allow never overrides this. Registered against `CatalogDiscoveryPolicyContext`, `ContractNegotiationPolicyContext`, and `TransferProcessPolicyContext` in `PolicyEvaluationExtension.registerPreValidators()` — deliberately not against `CatalogPolicyContext`/`CATALOG_SCOPE` (see the `CatalogDiscoveryConstraintFunction` scope-binding note above) and not wired into `IatpPatchExtension`.

Separately, `IatpPatchExtension` registers a `DefaultScopeExtractor` post-validator on every relevant `RequestPolicyContext` (catalog, negotiation, transfer, catalog-discovery, telemetry), forcing the DCP presentation request to always ask for `VerifiableCredential:read` — without this, a participant presenting only the VC types upstream's own scope inference decided to ask for might never hand over the `MembershipCredential`/`groups` claim these constraint functions need. The scope is `<alias>:VerifiableCredential:read`, built by `CoreConstants.readAllCredentialsScopes(alias)`, where `<alias>` is the `dse.dcp.scope.alias` setting (see [Configuration](#configuration)). On the consumer side it is the scope granted in the self-issued token; on the provider side it is the scope requested from the consumer's identity hub.

## Architecture

```
extensions/common/policies/
├── build.gradle.kts
├── src/main/java/org/eclipse/dse/iam/
│   ├── core/
│   │   ├── DefaultScopeExtractor.java        # PolicyValidatorRule: forces default scopes onto every request
│   │   ├── IatpPatchExtension.java           # ServiceExtension: registers DefaultScopeExtractor on 5 request contexts
│   │   └── RequestCatalogDiscoveryContext.java  # RequestPolicyContext + scope for the DCP request behind catalog discovery
│   └── policy/
│       ├── CredentialsUtils.java                 # shared statics: getCredentialList, parseListEncodedClaim, evaluateClaims/evaluateField/evaluateCollectionField, sanitizeClaims, sanitizeLeftOperand
│       ├── AbstractDynamicCredentialConstraintFunction.java  # thin base for the 3 constraint functions below, delegates to CredentialsUtils
│       ├── MembershipConstraintFunction.java     # "Membership" == "active" (holds any MembershipCredential)
│       ├── JsonPathCredentialConstraintFunction.java   # "GenericClaim.$.<Type>.<path>" EQ/NEQ/IN/HAS_PART/IS_NONE_OF
│       ├── CatalogDiscoveryConstraintFunction.java     # "RestrictedDiscoveryClaim.$.<Type>.<path>", shared claim-evaluation logic, narrower scope binding
│       ├── AcceptedTermsConstraintFunction.java  # declared-only acceptedTerms: validate EQ + absolute IRI, evaluate = tripwire
│       ├── ElapsedTimeConstraintFunction.java    # declared-only odrl:elapsedTime on delete duties: validate lt/lteq + xsd:duration, evaluate = tripwire
│       ├── DeclaredTermsPlacementValidator.java   # policy definition validator: delete/elapsedTime placement (permission duty or obligation only)
│       ├── DeclaredTermsPolicyContext.java       # PolicyContext + eox.profile.declared scope, never evaluated
│       ├── CatalogDiscoveryPolicyContext.java    # PolicyContext + CATALOG_DISCOVERY_SCOPE, used by federated-catalog-filter
│       ├── CredentialTypePredicate.java          # Predicate<VerifiableCredential> matching by type suffix
│       ├── NonFullMemberDefaultDenyValidator.java  # PolicyValidatorRule: default-deny non-FullMember participants unless allowed
│       ├── PolicyConstants.java                  # eox-policy terms, their IRIs in both namespaces (termIris, claimTermIri)
│       └── PolicyEvaluationExtension.java        # ServiceExtension: registers namespace, functions, scope bindings, declared scope, pre-validators
├── src/main/resources/META-INF/services/
│   └── org.eclipse.edc.spi.system.ServiceExtension   # IatpPatchExtension, PolicyEvaluationExtension
└── src/test/java/org/eclipse/dse/iam/{core,policy}/
```

Dependencies (`build.gradle.kts`): `spi/common-spi`, `spi/telemetry-service-spi`, `spi/federated-catalog-filter-spi` and `edc.spi.jsonld` (all `api`, since `CatalogDiscoveryPolicyContext` and the telemetry request-context type cross module boundaries), plus `implementation` on `edc.spi.{participant,catalog,contract,core,jwt,policy.engine,identitytrust}`, `edc.identitytrust.core` and `edc.lib.util`.

## Usage

Three policy shapes:

The examples use the compact `eox-policy:` form: with the connector's default context it expands to the stable namespace; with a request `@context` mapping `eox-policy` to the legacy namespace it expands to the legacy one. Both are accepted (see [Namespaces](#namespaces)).

**Membership (any active member):**
```json
{"leftOperand": "eox-policy:Membership", "operator": "odrl:eq", "rightOperand": "active"}
```

**Generic claim (e.g. `full-member` — exact membership type):**
```json
{
  "leftOperand": "eox-policy:GenericClaim.$.MembershipCredential.membership.membershipType",
  "operator": "odrl:eq",
  "rightOperand": "FullMember"
}
```

**Generic claim deny-list (`isNoneOf`):**
```json
{
  "leftOperand": "eox-policy:GenericClaim.$.DomainCredential.domain",
  "operator": "odrl:isNoneOf",
  "rightOperand": "['travel']"
}
```

**Restricted catalog discovery (e.g. `groups-emds`, #595 — list-valued claim):**
```json
{
  "leftOperand": "eox-policy:RestrictedDiscoveryClaim.$.MembershipCredential.groups",
  "operator": "odrl:hasPart",
  "rightOperand": "EMDS"
}
```
Matches a holder whose `MembershipCredential.groups` claim contains `"EMDS"`, whether that claim arrives as a real JSON-LD list, a JSON-LD-collapsed scalar (holder has exactly one group), or — defensively — a still-serialized string (Postgres array literal / JSON array text).

## Declared terms (not evaluated)

`odrl:reviewPolicy` (action, `http://www.w3.org/ns/odrl/2/reviewPolicy`), `eox-policy:acceptedTerms` (left operand, both namespaces), `odrl:delete` (action) and `odrl:elapsedTime` (left operand) are **declared, not evaluated** (#1064, #1087): the connector stores them in policy definitions and carries them in offers and agreements, but no negotiation, transfer, catalog or discovery check ever looks at them. Promotion to an enforced term is tracked by [#1009](https://gitlab.eona-x.org/eona-x/backlog/-/issues/1009).

They are bound only to the scope `eox.profile.declared` (`DeclaredTermsPolicyContext`), which nothing evaluates. EDC's validation only needs a binding, whatever the scope, while `ScopeFilter` drops rules and constraints bound to a scope other than the evaluated one.

What validation enforces on `acceptedTerms` (a `Duty` or a `Permission`):

- operator `odrl:eq` only;
- a plain-string right operand holding an `http(s)` IRI with an authority, or a `urn:` (`"https://example.org/terms/v1"`). Compact IRIs (`eox-policy:terms`) and other schemes (`ftp://`, `file://`, `data://`, `javascript://`) are rejected;
- anything else is rejected with a 400. A `Prohibition` carrying the term gets a 400 too (no function is registered for that rule kind).

The function's `evaluate` is a tripwire: if it is ever reached it reports `Declared term '...' is not evaluated` and returns `false`.

```json
{
  "@type": "odrl:Set",
  "odrl:permission": [{
    "odrl:action": "odrl:use",
    "odrl:duty": [{
      "odrl:action": "odrl:reviewPolicy",
      "odrl:constraint": [{
        "odrl:leftOperand": {"@id": "eox-policy:acceptedTerms"},
        "odrl:operator": {"@id": "odrl:eq"},
        "odrl:rightOperand": "https://example.org/terms/v1"
      }]
    }]
  }]
}
```

### `odrl:delete` + `odrl:elapsedTime` (#1087)

The ODRL core action `http://www.w3.org/ns/odrl/2/delete` and left operand `http://www.w3.org/ns/odrl/2/elapsedTime` are bound only to `eox.profile.declared`. They are full IRIs: there is no `eox-policy` namespace variant. Meaning: "the data is deleted within this time"; the reference event is the signature (finalization) of the contract agreement, where the period starts. Declared, not evaluated: nothing measures or enforces it. Rules, all rejected with a 400:

- positions: `odrl:delete` only as the action of a permission duty (`odrl:duty` under a permission) or of a policy-level `odrl:obligation`; `odrl:elapsedTime` only as a direct `odrl:constraint` of such a delete duty or obligation. Rejected everywhere else, including a `Permission` or `Prohibition` action, a duty nested under a `Prohibition` (`odrl:prohibition` > `odrl:duty`), `odrl:consequence`, `odrl:remedy`, action `odrl:refinement` and logical constraints (`odrl:and`, ...). Messages: `Action odrl:delete is only allowed on a Duty of a Permission or on an obligation, but was used on a Permission` (or `Prohibition`, `consequence`, `remedy`, `duty`) and `Left operand odrl:elapsedTime is only allowed as a direct constraint of an odrl:delete duty or obligation (...)`. EDC binds terms per IRI and its own validator never visits consequences, remedies or refinements, so this is a dedicated `DeclaredTermsPlacementValidator`, registered by `PolicyEvaluationExtension` for `edc:PolicyDefinition` in the `JsonObjectValidatorRegistry` (required injection; composed with EDC's validator; create and update, `PUT` included);
- a delete duty carrying `elapsedTime` is also checked at engine level: on another duty the function says `... is only allowed on a duty whose action is odrl:delete`;
- operator `odrl:lt` or `odrl:lteq` only (no `odrl:eq`). `lt` with a zero duration (`PT0S`, `P0D`, ...) is unsatisfiable and rejected; `lteq PT0S` is accepted;
- right operand: a plain-string `xsd:duration` of at most 64 characters (`P1Y2M`, `P30D`, `PT24H`, fractional seconds allowed); longer strings are rejected before parsing. Any value starting with `-` (`-P1D`, `-PT0S`), `24h`, the empty string, non-strings, malformed forms and the datatype IRI `http://www.w3.org/2001/XMLSchema#duration` are rejected. There is no maximum duration.

Canonical form: the right operand is the plain string (`"PT24H"`). A typed literal `{"@value": "PT24H", "@type": "xsd:duration"}` is accepted on input (covered by a test through JSON-LD expansion, EDC's transformers and the engine), but EDC drops the `@type`, so catalog and agreement output carry the plain string. This is not a public contract until interoperability with standard ODRL clients and other connectors is checked (tracked on [eona-x/backlog#1087](https://gitlab.eona-x.org/eona-x/backlog/-/issues/1087)). The function's `evaluate` is the same tripwire (`see #1087`).

```json
{
  "@type": "odrl:Set",
  "odrl:permission": [{
    "odrl:action": "odrl:use",
    "odrl:duty": [{
      "odrl:action": "odrl:delete",
      "odrl:constraint": [{
        "odrl:leftOperand": {"@id": "odrl:elapsedTime"},
        "odrl:operator": {"@id": "odrl:lteq"},
        "odrl:rightOperand": "PT24H"
      }]
    }]
  }]
}
```

**Deprecated: `{"@id": "..."}` right operands.** `policy-definition-iri-right-operand` flattens `"odrl:rightOperand": {"@id": X}` to the string `X`, so policies written that way still pass validation. That form is deprecated and its support will be dropped: upstream EDC rejects it with a 400 since [eclipse-edc/Connector#6164](https://github.com/eclipse-edc/Connector/pull/6164) (a right operand is a literal, and an identifier is a plain string). Write the plain string. `{"@id"}` stays fine for `leftOperand`, `operator` and `action`.

**Fail-open when everything is declared.** There is deliberately no guard: a policy whose permissions carry only declared terms evaluates as an empty policy, so it is open to every `FullMember`. `NonFullMemberDefaultDenyValidator` still applies at negotiation, transfer and discovery, and at catalog scope the offer is visible to all.

**Second fail-open path.** A permission whose action is `odrl:reviewPolicy` is dropped whole by catalog, negotiation, transfer and discovery scopes, constraints included. Any `Membership`, `GenericClaim` or `RestrictedDiscoveryClaim` placed on it passes validation but is not enforced. Whether to reject such policies (all-declared permissions, evaluated constraints under a declared action, or `reviewPolicy` as a Permission action at all, allowing it only as a Duty or obligation) is a separate decision, tracked by [#1065](https://gitlab.eona-x.org/eona-x/backlog/-/issues/1065).

`odrl:delete` (#1087): rejected at the management API on create and update when used as a Permission or Prohibition action. At engine level a delete `Permission` still validates and is dropped whole at evaluation, constraints included (direct service or store calls, definitions stored before this check, `POST /policydefinitions/{id}/validate`); pinned by `engineLevel_deletePermissionAndProhibition_stillValidateAndAreDropped_seeBacklog1065`, see [#1065](https://gitlab.eona-x.org/eona-x/backlog/-/issues/1065).

## Error Reporting

There is no `Monitor` logging in this module (the `Monitor` injected into `PolicyEvaluationExtension` is unused) — failures surface exclusively through `PolicyContext.reportProblem(...)`, collected on the context and returned to the caller (negotiation/transfer rejection message, or a dropped catalog entry). Distinct problems reported:

- Unsupported operator for the constraint (`checkOperator`)
- Invalid/unhandled left-operand shape
- Right-operand not equal to `"active"` (`MembershipConstraintFunction`)
- No `"vc"` claim, wrong type, or empty VC list on the `ParticipantAgent` (`getCredentialList`)
- No credential of the expected type found, or no `credentialSubject` on it
- Left-operand path with fewer than two dot-separated segments
- Operator not supported for the claim's actual shape (e.g. `EQ` on a list claim, or anything but `HAS_PART`/`IS_NONE_OF` on a list)
- Empty `IN` or `IS_NONE_OF` right-operand, reported as `Right operand of <operator> must list at least one value.` (an empty deny-list fails closed instead of admitting everyone)
- Malformed `IN` right-operand (not a `List` and not a bracketed array string), reported by `JsonPathCredentialConstraintFunction` (`GenericClaim`) only: `CatalogDiscoveryConstraintFunction` parses leniently, turns bad input into an empty list, and then fails with the "must list at least one value" error

## Wiring / Deployment

Included in the Gradle build (`settings.gradle.kts`) and pulled into every launcher whose runtime needs to evaluate DSE policies:

```kotlin
// launchers/control-plane/control-plane-base/build.gradle.kts
// launchers/federated-catalog/federated-catalog-base/build.gradle.kts
// launchers/federated-catalog-filter/federated-catalog-filter-base/build.gradle.kts
// launchers/telemetry-service/telemetry-service-base/build.gradle.kts
// launchers/telemetry-agent/telemetry-agent-base/build.gradle.kts
runtimeOnly(project(":extensions:common:policies"))

// core/telemetry-agent-core/build.gradle.kts
implementation(project(":extensions:common:policies"))

// extensions/federated-catalog/filter/build.gradle.kts
implementation(project(":extensions:common:policies"))
```

`ServiceLoader` picks up `IatpPatchExtension` and `PolicyEvaluationExtension` automatically on any of those runtimes; no further configuration required.

### Configuration

| Key | Required | Default | Description |
|-----|----------|---------|-------------|
| `dse.dcp.scope.alias` | no | `org.eclipse.dse.vc.type` | VC-type scope alias `IatpPatchExtension` puts in DCP presentation-query scopes. |

This is the only `@Setting` of the module.

The default is the legacy EONA-X alias, so an unconfigured runtime behaves as before. Set it to `org.eclipse.dspace.dcp.vc.type` (DCP 1.0 standard, used by mds-edc 2.6.2 and IdentityHub 0.18) to talk to DCP-1.0-compliant counterparts (eona-x/backlog#1037). Rules:

- Switch only once every EONA-X identity hub accepts that alias (`DseScopeToCriterionTransformer` accepts `org.eclipse.dse.vc.type`, `org.eclipse.dspace.dcp.vc.type` and `org.eclipse.edc.vc.type`), otherwise EONA-X participants stop understanding each other.
- Exactly one alias is emitted. An identity hub rejects the whole presentation query as soon as one scope carries an alias it does not know (upstream `CredentialQueryResolverImpl.parseScopes`), so emitting several aliases would break exchanges instead of widening them.
- The same key is read by `FederatedCatalogFilteringExtension` (participant control plane, scope granted to the authority catalog filter) and `VcCatalogFilterExtension` (authority federated catalog filter, scope requested from the participant). Switch those runtimes together so the granted and requested scopes carry the same alias.
- The value must be one of the `VcTypeScopeAlias` values (`org.eclipse.dse.vc.type`, `org.eclipse.dspace.dcp.vc.type`, `org.eclipse.edc.vc.type`; case and surrounding whitespace ignored). Any other value, including an empty one, fails the runtime at startup with an `EdcException` (`VcTypeScopeAlias.fromSetting`; an unset key resolves to `VcTypeScopeAlias.DSE`), instead of letting the counterpart identity hub reject every presentation query.

### Data Migration for Pre-Existing Deployments

`CatalogDiscoveryConstraintFunction`/`groups-emds` (#595) depends on the `MembershipCredential` credential definition mapping the `groups` attestation field into `credentialSubject.groups`. This mapping is new — any deployment whose `membership-credential-def` was created before this fix (any format: `{input:"groups", output:"credentialSubject.groups", required:false}`) will keep issuing VCs with no `groups` claim at all, and the constraint will always report "no matching claim" regardless of policy or attestation content, until the credential definition is patched:

```
PUT .../issueradmin/v1alpha/participants/<issuer_did_b64>/credentialdefinitions
```
```json
{
  "id": "<existing-membership-credential-def-id>",
  "attestations": ["<existing-membership-attestation-def-id>"],
  "credentialType": "MembershipCredential",
  "jsonSchemaUrl": "https://example.com/schema/membership-credential.json",
  "validity": "315360000",
  "format": "VC1_0_JWT",
  "mappings": [
    {"input": "name", "output": "credentialSubject.name", "required": true},
    {"input": "membership_type", "output": "credentialSubject.membership.membershipType", "required": true},
    {"input": "membership_start_date", "output": "credentialSubject.membership.since", "required": true},
    {"input": "groups", "output": "credentialSubject.groups", "required": false}
  ],
  "rules": []
}
```
(no `GET` on `credentialdefinitions`, only `POST`/`PUT` — confirm the existing `mappings` via DB before assuming they're missing `groups`.)

Also make sure the holder's attestation actually carries the `groups` value the mapping will forward — the credential definition only *maps* the field, it doesn't invent its content:

```
POST/PUT .../issueradmin/v1alpha/participants/<issuer_did_b64>/attestation-membership
```
```json
{
  "id": "did:web:apim.dev.dataspace.eona-x.org:amadeus:ih:did",
  "name": "amadeus",
  "holderId": "did:web:apim.dev.dataspace.eona-x.org:amadeus:ih:did",
  "membershipType": "FullMember",
  "groups": ["EMDS"]
}
```
(POST if the holder has no attestation record yet, PUT — same body — if it already exists; the admin API returns 409 on POST in that case.)

The mapping change is not retroactive: VCs already sitting in `credential_resource` were issued under the old mapping and permanently lack `groups`. Since `getCredentialList` returns the holder's whole VC list with no ordering, and `JsonPathCredentialConstraintFunction`, `CatalogDiscoveryConstraintFunction` and `NonFullMemberDefaultDenyValidator` take the first matching credential (`findFirst`), a pre-migration VC left in place can keep winning policy evaluation over a freshly re-issued one. Every holder needs its old `MembershipCredential`(s) purged and re-requested after the mapping fix:

```
GET .../identity/v1alpha/participants/<holder_did_b64>/credentials?type=MembershipCredential
```
→ collect every `"id"` in the response, then for each:
```
DELETE .../identity/v1alpha/participants/<holder_did_b64>/credentials/<id>
```
then re-request:
```
POST .../identity/v1alpha/participants/<holder_did_b64>/credentials/request
```
```json
{
  "issuerDid": "did:web:apim.dev.dataspace.eona-x.org:authority:ih:did",
  "holderPid": "did:web:apim.dev.dataspace.eona-x.org:amadeus:ih:did",
  "credentials": [
    {"format": "VC1_0_JWT", "type": "MembershipCredential", "id": "<existing-membership-credential-def-id>"}
  ]
}
```
Decode the returned `rawVc` (JWT, 2nd `.`-separated base64 segment) and confirm `credentialSubject.groups` is present before re-testing the policy.

## Configuration

No `@Setting` in this module.

## Tests

- `CredentialsUtils`-level coverage lives inside each caller's own test class (no direct test of the utility class in isolation).
- `MembershipConstraintFunctionTest`, `CredentialTypePredicateTest`, `DefaultScopeExtractorTest`, `PolicyEvaluationExtensionTest`, `NonFullMemberDefaultDenyValidatorTest` — one test class per remaining class.
- `JsonPathCredentialConstraintFunctionTest` / `CatalogDiscoveryConstraintFunctionTest` — parameterized `evaluate` matrix (EQ/NEQ/IN/HAS_PART/IS_NONE_OF, namespaced claim keys, nested paths) plus dedicated cases for: scalar `HAS_PART` (JSON-LD singleton collapse), list `HAS_PART`, Postgres array-literal string claim, JSON array string claim, empty list-encoded string. The two production classes still differ in their `IN` right-operand parsing (`CatalogDiscoveryConstraintFunction.parseToList` vs `JsonPathCredentialConstraintFunction.parseRightOperandForInOperator`/`parseArrayString`) and left-operand term (`GENERIC_CLAIM_CONSTRAINT` vs `RESTRICTED_CATALOG_DISCOVERY_CONSTRAINT`, both resolved in every namespace via `PolicyConstants.claimTermIri`), but the claim-evaluation core (`evaluateClaims`/`evaluateField`/`evaluateCollectionField`/`sanitizeClaims`/`sanitizeLeftOperand`) that used to be duplicated between them now lives once in `CredentialsUtils` — the two test classes still test it independently through each subclass's `evaluate`.
- `StablePolicyNamespaceTest` (#799) — every case under both namespaces, the stable result compared with its legacy twin: the three functions' `canHandle`/`evaluate`, the scope bindings, a real `PolicyEngineImpl` + `RuleBindingRegistryImpl` wired by `PolicyEvaluationExtension` (catalog, negotiation, transfer and catalog-discovery scopes), policy validation (stable left operands accepted, unknown terms still rejected), the `NonFullMemberDefaultDenyValidator` allow constraint, and the `eox-policy` prefix.
- `DeclaredElapsedTimeTest` (#1087) — real engine: a `delete` duty with `elapsedTime` passes validation as a permission duty and as a policy-level obligation; `elapsedTime` on a non-`delete` duty, a Permission or a Prohibition is rejected; operators `lt`/`lteq` only; the `xsd:duration` matrix (negative, malformed, `24h`, datatype IRI, 64-character limit, `lt` zero); `delete`/`elapsedTime` are bound to the declared scope only (no evaluated, `*` or future scope) and no other ODRL term leaks into it; declared terms are filtered out of the evaluated scopes; `evaluate` is a tripwire; the extension registers the declared terms placement validator.
- `DeclaredTermsPlacementValidatorTest` (#1087) — on real JSON-LD expansion and hand-written expanded legacy action shapes: `delete` accepted on permission duties and obligations only (rejected on Permission, Prohibition, consequence, remedy); `elapsedTime` accepted only as a direct constraint of a delete duty or obligation (rejected on permissions, prohibitions, other duties, consequences, remedies, refinements, logical constraints).
- `DeclaredTermsTest` (#1064) — real engine: `reviewPolicy`/`acceptedTerms` pass validation (Duty and Permission, both namespaces), bad operators and non-IRI right operands (including compact IRIs such as `eox-policy:terms`) are rejected on both rule kinds, Prohibitions are rejected, the declared scope is registered and only the declared terms are bound to it, declared terms are filtered out at catalog, negotiation, transfer and discovery (FullMember permitted, Membership still denies), a declared-only policy and a `reviewPolicy` permission carrying an enforced constraint are stored and not enforced (#1065), and the function's `evaluate` is a tripwire.
- `NonFullMemberDefaultDenyValidatorTest` — calls `apply(Policy, C)` directly against fixture `ParticipantAgent`/`Policy`/VC data (same seam style as the constraint-function tests, no live `PolicyEngine`/DCP presentation); covers FullMember with/without allow, non-FullMember with matching/non-matching (wrong operator, wrong value, nested in a `MultiplicityConstraint`) allow, no-`MembershipCredential` with/without allow, and a malformed `vc` claim.
- `IatpPatchExtensionTest` (#1037) — builds the extension through the EDC injector (`DependencyInjectionExtension`), so `dse.dcp.scope.alias` is read from config as at boot. For every `VcTypeScopeAlias` and each of the 5 `RequestPolicyContext`s, runs the registered post-validator and asserts it adds exactly `<alias>:VerifiableCredential:read`; an unset key gives the legacy alias; an empty or unknown value makes `initialize` throw an `EdcException` before any post-validator is registered.

```bash
./gradlew :extensions:common:policies:test
```

## Functional / Live Testing

Unit tests prove the constraint logic in isolation (in-memory `ParticipantAgent`/`VerifiableCredential` fixtures, no real DCP presentation, no real DB-backed claim). They don't prove that a claim genuinely arrives in the shape the fix assumes once it has gone through real Postgres storage, real VC issuance, and a real DCP presentation exchange. That gap was closed against the `david2107` Local Playground.

### Reasoning

The playground's `membership_attestation.groups` was a Postgres `text[]` column at the time of this test. The schema now in this repository (`membership-attestation-schema.sql`) defines `groups` as `varchar` with default `'[]'`, stored as a JSON array string, so the raw array-literal case below does not match the current in-repo store. Upstream's generic `DatabaseAttestationSource` reads it via `ResultSet.getString()`, which returns the raw array-literal text (`{EMDS,TOUR}`), not a list — the exact case `parseListEncodedClaim` exists to handle. To actually exercise that code path (not just the unit-test fixture), the playground's `attestation_definitions.attestation_type` was reset to upstream's plain `"database"` (an earlier attempt at fixing this at the attestation-source layer, via a `dse-database` decorator extension, was removed once the evaluator-side fix made it redundant), the `MembershipCredential`s were re-issued so `groups` would genuinely be re-serialized as the raw Postgres literal, and the real transfer flow was run end to end.

### Scenarios covered

| Scenario | `--policy-type` | Participant | Expected | Result |
|---|---|---|---|---|
| Group match | `groups-emds` | eonax (`groups={EMDS}`) | negotiation FINALIZED, transfer STARTED | passed |
| Group mismatch | `groups-emds` | consumer (`groups={}`) | negotiation rejected on `HAS_PART` constraint | passed — provider log: `Contract offer rejected as invalid: ... Constraint '...groups' HAS_PART 'EMDS'` |
| Unrelated claim path (regression) | `full-member` | consumer (`membershipType=FullMember`) | negotiation passes (exercises the `EQ` branch in the same file, untouched by the #595 fix) | passed |

The group-match transfer initially failed with `No dataplane found` (`TransferProcessManagerImpl`, `UnrecoverableEntityStateException`) — unrelated to this fix: the control-plane pods had just been redeployed (new image tag) and lost their in-memory data-plane registration; `kubectl rollout restart deployment <participant>-dataplane` forced re-registration, after which the transfer completed.

### Result

```
Negotiation + transfer run end-to-end for --policy-type groups-emds and --policy-type full-member
```

All three scenarios above passed against the real deployment, confirming `parseListEncodedClaim` behaves the same live as asserted by the unit tests — the risk the unit tests alone couldn't cover (real Postgres array-literal serialization, real DCP presentation, real policy evaluation against a live negotiation) is now closed.


## References

- Domain README: [common](../README.md), section "ODRL policy evaluation with DID validation".
- [ODRL cheat sheet](../../../docs/reference/odrl-cheat-sheet.md): generic ODRL syntax, and a summary
  of the actions and left operands bound in this dataspace. The DSE terms are specified here.
