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

*W3C Recommendation — ODRL 2.2 — https://www.w3.org/TR/odrl-model/*
