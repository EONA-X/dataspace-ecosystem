# Flow: attestation and issuance

Part of the [credentials domain](../README.md).

Issuing a `MembershipCredential` or a `DomainCredential` takes two separate steps:

| Step | What happens | Trigger |
|------|--------------|---------|
| 1. Store the attestation | The attestation API writes a row in `membership_attestation` or `domain_attestation` | Issuer operator |
| 2. Issue the VC | The issuance engine reads the row, maps columns to `credentialSubject` claims and signs the VC | Holder credential request |

```mermaid
sequenceDiagram
    participant Op as Issuer operator
    participant API as Attestation API (issuer admin)
    participant DB as Issuer DB
    participant Holder as Holder (identity hub)
    participant Engine as Issuance engine (issuer service)

    Op->>API: POST .../attestation-membership or .../attestation-domain
    API->>DB: insert attestation row
    Holder->>Engine: credential request
    Engine->>DB: read row via attestation definition (table + datasource)
    Engine->>Engine: map columns to credentialSubject (credential definition)
    Engine-->>Holder: signed VC (VC1_0_JWT)
```

## 1. Attestation API

Both controllers are registered on the `ISSUERADMIN` web context and use `Versions.UNSTABLE` from
`org.eclipse.edc.identityhub.api` (value `/v1alpha`, IdentityHub `issuer-admin-api-configuration`).

| Credential | Base path | Controller |
|------------|-----------|------------|
| Membership | `{UNSTABLE}/participants/{participantContextId}/attestation-membership` | `extensions/issuer-service/membership-attestation-api/src/main/java/org/eclipse/edc/issuerservice/api/MembershipAttestationApiController.java` |
| Domain | `{UNSTABLE}/participants/{participantContextId}/attestation-domain` | `extensions/issuer-service/domain-attestation-api/src/main/java/org/eclipse/edc/issuerservice/api/DomainAttestationApiController.java` |

Operations, identical on both paths:

| HTTP | Path | Action | Success |
|------|------|--------|---------|
| `POST` | `/` | Create, returns the id of the request body. For Domain, both stores ignore that id and generate their own, so the returned id is not the stored one | `201 Created` |
| `PUT` | `/` | Update | `204 No Content` (void method) |
| `DELETE` | `/{id}` | Delete | `204 No Content` (void method) |
| `POST` | `/request` | Query with a `QuerySpec` | `200 OK` |

Store failures go through EDC's `ServiceResultHandler.exceptionMapper`.

Differences between the two APIs:

- **Domain**: create and update throw `NotAuthorizedException` when `authorized.domain.issuance` is empty or differs
  from the request's `domain`. Delete and query are not checked.
- **Membership**: no business check. `membershipStartDate` is set to `Instant.now()` on create and update.
  `groups` defaults to an empty list when absent.

## 2. Stores and tables

| Store | Default | Production | Table |
|-------|---------|------------|-------|
| Membership | `InMemoryMembershipAttestationStore` (registered by `IssuerServiceDefaultServicesExtension`) | `SqlMembershipAttestationStore` | `membership_attestation` |
| Domain | `InMemoryDomainAttestationStore` (registered by `DomainIssuerServiceDefaultServicesExtension`) | `SqlDomainAttestationStore` | `domain_attestation` |

DDL, from `extensions/issuer-service/issuer-service-migration/src/main/resources/db/migration/issuer-service/V20260801.5__complete_0_14_0_baseline_legacy_tables.sql`:

```sql
CREATE TABLE IF NOT EXISTS membership_attestation
(
    membership_type       varchar                             not null,
    holder_id             varchar                             not null,
    name                  varchar                             not null,
    membership_start_date timestamp default now()             not null,
    groups                varchar   default '[]'              not null,
    id                    varchar   default gen_random_uuid() not null
        constraint attestations_pk
            primary key
);

CREATE TABLE IF NOT EXISTS domain_attestation
(
    holder_id varchar                             not null,
    domain    varchar                             not null,
    id        varchar   default gen_random_uuid() not null,
    constraint domain_attestations_pk primary key (id)
);
```

`groups` is stored as a JSON array string (`SqlMembershipAttestationStore.toGroupsList`).

## 3. Attestation and credential definitions

The issuance engine links a table to a credential type through two upstream issuer-service objects. The values
below are the ones the system tests provision in
`system-tests/runner/src/testFixtures/java/org/eclipse/edc/test/system/AbstractAuthority.java`. The definitions
are data, not code: a deployment creates its own through the issuer admin API (see the end of this section).

| | Membership | Domain |
|---|---|---|
| Attestation definition id | `membership-attestation-def-1` | `domain-attestation-def-1` |
| Attestation type | `database` | `database` |
| `dataSourceName` | `membership` | `domain` |
| `tableName` | `membership_attestation` | `domain_attestation` |
| Credential definition id | `membership-credential-def-1` | `domain-credential-def-1` |
| `credentialType` | `MembershipCredential` | `DomainCredential` |
| Format | `VC1_0_JWT` | `VC1_0_JWT` |
| Validity | `365 * 10` days | `365 * 10` days |

Claim mappings (column to claim):

| Credential | Column | Claim |
|------------|--------|-------|
| Membership | `name` | `credentialSubject.name` |
| Membership | `membership_type` | `credentialSubject.membership.membershipType` |
| Membership | `membership_start_date` | `credentialSubject.membership.since` |
| Domain | `domain` | `credentialSubject.domain` |

The system tests do not map `groups`, so the `MembershipCredential`s they issue carry no `groups` claim. A policy that reads `MembershipCredential.groups` (see
[extensions/common/policies/README.md](../../../extensions/common/policies/README.md)) cannot match until the
credential definition gets the mapping `{"input": "groups", "output": "credentialSubject.groups", "required": false}`:
see "Data Migration for Pre-Existing Deployments" in the policies README for the `PUT` that adds it.

Both definitions are created through the issuer admin API under `/v1alpha/participants/{base64 DID}/attestations`
and `/v1alpha/participants/{base64 DID}/credentialdefinitions` (same file).
