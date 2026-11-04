# ODRL Cheat Sheet

## Policy Types

| Type | Description |
|------|-------------|
| `odrl:Set` | Generic rules, no parties required |
| `odrl:Offer` | Assigner proposes terms, no assignee yet |
| `odrl:Agreement` | Both assigner + assignee present — binding contract |

---

## Core Structure

| Property | Description |
|----------|-------------|
| `uid` | Unique IRI identifying the policy |
| `target` | Asset the rule applies to |
| `assigner` | Party granting rights |
| `assignee` | Party receiving rights |
| `action` | The verb — what can/cannot be done |

---

## Rule Types

| Rule | Description |
|------|-------------|
| `permission` | What is explicitly **allowed** |
| `prohibition` | What is explicitly **forbidden** |
| `obligation` / `duty` | What **must** be done (e.g. pay, attribute) |

---

## Common Actions

`use` · `play` · `display` · `distribute` · `reproduce` · `modify` · `derive` · `commercialize` · `attribute` · `share` · `shareAlike` · `print` · `annotate` · `aggregate` · `install` · `execute` · `read` · `write`

---

## Constraints

### leftOperand values

| Operand | Description |
|---------|-------------|
| `spatial` | Geographic region |
| `temporal` | Date/time range |
| `count` | Max number of uses |
| `purpose` | Allowed use case |
| `industry` | Sector scope |
| `payAmount` | Fee required |
| `language` | Language filter |
| `dateTime` | Exact timestamp |
| `elapsedTime` | Duration limit |
| `recipient` | Target audience |
| `systemDevice` | Device type |
| `resolution` | Quality/size cap |

### Operators

`eq` · `neq` · `lt` · `lteq` · `gt` · `gteq` · `isA` · `hasPart` · `isPartOf` · `isAllOf` · `isAnyOf` · `isNoneOf`

---

## Minimal JSON-LD Example

```json
{
  "@context": "http://www.w3.org/ns/odrl/2/",
  "@type": "Agreement",
  "uid": "http://example.com/policy/1",
  "permission": [{
    "target":   "http://example.com/asset/song.mp3",
    "assigner": "http://example.com/party/label",
    "assignee": "http://example.com/party/user",
    "action":   "play",
    "constraint": [{
      "leftOperand":  "spatial",
      "operator":     "eq",
      "rightOperand": "http://dbpedia.org/resource/Europe"
    }]
  }]
}
```

---

## Policy Relations

| Property | Description |
|----------|-------------|
| `inheritFrom` | Inherit rules from another policy |
| `conflict` | Resolve clashes: `perm` · `prohibit` · `invalid` |
| `profile` | Domain-specific vocabulary extension |

---

## Serializations

| Format | Use case |
|--------|----------|
| JSON-LD | Web & API contexts (most common) |
| Turtle / RDF-XML | Linked data / semantic web |
| XML | Legacy / enterprise systems |

---

## Key Ecosystems

| Ecosystem | Use |
|-----------|-----|
| GAIA-X / IDS | Data spaces & B2B data sharing |
| Solid / LDP | Personal data pods, access control |
| Creative Commons | CC licenses mapped to ODRL |
| AI / ML data | Training data usage restrictions |

---

## Mental Model

```
Policy → Rule (permission | prohibition | obligation)
       → Action (play, distribute…)
       → on Target (asset IRI)
       + Constraint? (spatial, temporal…)
```

---

## In this dataspace

The sections above describe generic ODRL 2.2. A connector of this dataspace accepts a much smaller
set. The DSE terms are specified in
[extensions/common/policies/README.md](../../extensions/common/policies/README.md).

### Actions

| Action | Status | Source |
|--------|--------|--------|
| `odrl:use` | Bound to the catalog, negotiation, transfer and catalog-discovery scopes. | `PolicyEvaluationExtension.java` |
| `odrl:transfer`, `odrl:share`, `odrl:distribute` | Bound to the same four scopes. | `PolicyEvaluationExtension.java` (`ADDITIONAL_ODRL_ACTIONS`) |
| `odrl:reviewPolicy` | Declared only: bound to the scope `eox.profile.declared`, never evaluated. | `PolicyEvaluationExtension.java` |

### Validation of unbound terms

When `edc.policy.validation.enabled` is `true` (the default, upstream `ControlPlaneServicesExtension`),
creating or updating a policy definition fails for any action or left operand that is not bound to a
scope (`action '...' is not bound to any scopes`, `leftOperand '...' is not bound to any scopes`,
upstream `PolicyValidator`). The other generic actions (`play`, `print`, ...) and the generic left
operands (`spatial`, `dateTime`, `purpose`, ...) listed above are not bound, so they are rejected.
Upstream EDC also binds its own left operand `edc:inForceDate` (`ContractExpiryCheckFunction`).

### Left operands

DSE left operands use the `eox-policy:` prefix:

| Left operand | Operators | Scopes |
|--------------|-----------|--------|
| `eox-policy:Membership` | Right operand must be the literal `"active"`; the operator is not checked. Passes when the participant holds any `MembershipCredential`. | catalog, negotiation, transfer, catalog discovery |
| `eox-policy:GenericClaim.$.<CredentialType>.<path>` | `eq`, `neq`, `isPartOf` (`IN`), `hasPart`, `isNoneOf` | negotiation, transfer |
| `eox-policy:RestrictedDiscoveryClaim.$.<CredentialType>.<path>` | `eq`, `neq`, `isPartOf` (`IN`), `hasPart`, `isNoneOf` | catalog discovery, negotiation, transfer |
| `eox-policy:acceptedTerms` | `eq` only, with an `http(s)` or `urn:` IRI as plain-string right operand. Declared only, never evaluated. | `eox.profile.declared` |

The operators of `GenericClaim` are the `SUPPORTED_OPERATORS` of `JsonPathCredentialConstraintFunction`
(`EQ`, `NEQ`, `IN`, `HAS_PART`, `IS_NONE_OF`); `CatalogDiscoveryConstraintFunction` supports the same
list. The other ODRL operators (`lt`, `gt`, `isA`, `isAllOf`, `isAnyOf`, ...) are reported as
unsupported.

---

*W3C Recommendation — ODRL 2.2 — https://www.w3.org/TR/odrl-model/*
