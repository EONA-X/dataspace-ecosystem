# Eclipse EDC (Eclipse Dataspace Components) Cheatsheet

*As of 2026-11-26. Checked against the EDC 0.15.0 sources (the version this repository pins), this repository's code, and the upstream GitHub organizations and spec sites.*

## 1. The ecosystem at a glance

- **EDC (the framework)**: EDC provides a framework for sovereign data sharing between organizations. It implements the Dataspace Protocol (DSP) as well as GAIA-X related protocols, and it is designed to be extensible to support other protocols and integrate with different ecosystems.
- **Specifications** (separate Eclipse projects) and **conformance tools**:

| GitHub organization | Role | Key repositories |
|---|---|---|
| `eclipse-edc` | Implementation (Java) | Connector, IdentityHub, Samples, Technology-* |
| `eclipse-dataspace-hub` | Reference dataspace | MinimumViableDataspace (MVD) |
| `eclipse-dataspace-protocol-base` | **DSP** spec | DataspaceProtocol, BestPractices |
| `eclipse-dataspace-dcp` | **DCP** spec (identity and trust) | decentralized-claims-protocol |
| `eclipse-dataplane-signaling` | **DPS** spec (control plane <-> data plane) | dataplane-signaling, profiles, endpoint-type-registry |
| `eclipse-dataplane-core` | Multi-language data plane **SDK** | dataplane-sdk-java/go/rust/net |
| `eclipse-dataspacetck` | **TCK** (conformance tests) | dsp-tck, dcp-tck, dps-tck |

```
        DCP (identity / VC)
   ┌──────────────┐      ┌──────────────┐
   │ IdentityHub  │      │ IdentityHub  │
   └──────┬───────┘      └──────┬───────┘
   ┌──────┴───────┐  DSP  ┌─────┴────────┐
   │ Control Plane│◄─────►│ Control Plane│
   └──────┬───────┘       └──────┬───────┘
     DPS  │                     │ DPS
   ┌──────┴───────┐  data ┌─────┴────────┐
   │ Data Plane   │◄─────►│ Data Plane   │
   └──────────────┘       └──────────────┘
      Provider               Consumer
```

## 2. Key concepts

| Concept | Quick definition |
|---|---|
| **Participant** | Identified organization (often by a DID) |
| **Asset** | Exposed data, with a `DataAddress` that tells where and how to access it |
| **Policy (ODRL)** | Permissions, prohibitions and obligations, with constraints |
| **Contract Definition** | Links assets (selector) to an *access policy* and a *contract policy* |
| **Catalog / Dataset / Offer** | DCAT view of what a provider offers to the consumer |
| **Contract Negotiation** | DSP exchange that results in a **Contract Agreement** |
| **Transfer Process** | Transfer governed by an agreement, orchestrated by the control plane |
| **Data Flow** | Actual execution of the transfer, handled by the data plane |
| **EDR** | *Endpoint Data Reference*: endpoint and token for a pull-mode transfer |
| **Push / Pull** | Push: the provider sends the data. Pull: the consumer fetches it |

## 3. `eclipse-edc` repositories (26 in total)

**Active:**
- **Connector**: core EDC services, including data plane and control plane
- **IdentityHub**: VC wallet and DCP implementation. It is one of the two open source DCP implementations, the other being the Tractus-X Managed Identity Wallet.
- **Fleet**: fleet management components
- **Samples**, **DataDashboard** (TypeScript UI), **Runtime-Metamodel**, **GradlePlugins**
- **Technology-Aws / Azure / Gcp**: cloud-specific extensions
- **eclipse-edc.github.io** (documentation site), **Collateral**, **Publications**, **json-ld-context**, **.github**, **.eclipsefdn**

**Archived (10):** FederatedCatalog, CompatibilityTests, Release, Template-Basic, docs, RegistrationService, JenkinsPipelines, Virtual-Connector (core components for a virtualized, multi-tenant control plane), Technology-HuaweiCloud, TrustFrameworkAdoption.

### Connector repository structure
- `spi/`: the main extension point. It holds the interfaces to implement and the essential model classes.
- `core/`: the essential building blocks such as `TransferProcessManager`, `ProvisionManager`, `DataFlowManager`, the protocol engine and policy handling
- `extensions/`: technology- or cloud-specific code, for example a CosmosDB store or an Azure KeyVault vault
- `data-protocols/`: communication protocol implementations, such as DSP
- Other folders: `dist/bom`, `system-tests`, `docs/developer` (decision records)

## 4. Dataspace Protocol (DSP)

- The spec defines the schemas and protocols used to publish data, negotiate agreements and access data within a dataspace.
- Versions: 0.8 and 2024-1 were published under IDSA governance. Later versions are developed in the Eclipse project, with 2024-1 as the initial contribution. The TCK currently supports version 2025-1.
- Three sub-protocols, plus a metadata endpoint: **Catalog**, **Contract Negotiation**, **Transfer Process**, and the version endpoint.

**HTTP endpoints (DSP binding)**

For DSP 2025-1, EDC mounts the catalog, negotiation and transfer endpoints under the version path `/2025-1` (for example `/2025-1/negotiations/request`). The version endpoint has no prefix.
```
GET  /.well-known/dspace-version            # supported versions (no version prefix)
POST /2025-1/catalog/request                # CatalogRequestMessage
GET  /2025-1/catalog/datasets/{id}
POST /2025-1/negotiations/request           # ContractRequestMessage (initial)
POST /2025-1/negotiations/{pid}/request|offers|events|agreement|agreement/verification|termination
GET  /2025-1/negotiations/{pid}
POST /2025-1/transfers/request              # TransferRequestMessage
POST /2025-1/transfers/{pid}/start|completion|suspension|termination
GET  /2025-1/transfers/{pid}
```

**State machines**
```
Contract Negotiation : REQUESTED → OFFERED → ACCEPTED → AGREED → VERIFIED → FINALIZED   (+ TERMINATED)
Transfer Process     : REQUESTED → STARTED ⇄ SUSPENDED → COMPLETED                      (+ TERMINATED)
```
The correlation identifiers are `consumerPid` and `providerPid`. Messages are JSON-LD. In DSP 2025-1 they use the context `https://w3id.org/dspace/2025/1/context.jsonld` with unprefixed terms; the `dspace:` prefix only applies to the deprecated DSP 0.8 namespace (`https://w3id.org/dspace/v0.8/`).

## 5. Decentralized Claims Protocol (DCP)

- DCP defines protocols to assert a participant's identity, issue verifiable credentials and present them, with a decentralized architecture for verification and trust.
- It is an interoperable overlay on DSP, designed to preserve privacy and limit the risk of network disruption.
- Scope: a self-issued identity token format, a protocol to store and present VCs, and a protocol to request credentials from an issuer
- Release: version 1.0.0 published on 2025-07-18; the latest published spec is v1.0.1 (the spec site redirects to it).
- Origin: DCP was first developed in Tractus-X, then adopted by Catena-X and EONA-X.

**The three parts:**
1. **Self-Issued ID Token**: a JWT signed with the key of the participant's DID (`did:web`). It contains an access token for the Credential Service.
2. **Verifiable Presentation Protocol**: endpoints to store and resolve identity resources, with a secure token exchange; it relies on the VC Data Model, DIF Presentation Exchange and JWT.
3. **Credential Issuance Protocol**: endpoints and messages used to request credential issuance from a Credential Issuer.

**Typical flow**
```
Consumer → STS : gets an SI token (with access token and scopes)
Consumer → Provider (DSP + Authorization: Bearer <SI token>)
Provider : resolves the DID, finds the "CredentialService" service
Provider → POST {credentialService}/presentations/query (PresentationQueryMessage, scope)
         ← PresentationResponseMessage (VP)
Provider : verifies the VCs (trusted issuer, status, expiry) then evaluates the policy
Scope : org.eclipse.edc.vc.type:MembershipCredential:read
```

## 6. Data Plane Signaling (DPS) and Dataplane Core

- DPS is a spec for interoperable communication between DSP control planes and data planes. Version 1.0-RC4 is considered stable.
- There are two OpenAPIs: one for the **control-plane**, the other for the **data-plane**. Base URL: `/signaling/v1`.

**Endpoints exposed by the data plane** (from the OpenAPI)
```
POST /dataflows/prepare            → 200 PREPARED  | 202 PREPARING (+ Location)
POST /dataflows/start              → 200 STARTED   | 202 STARTING  (+ dataAddress if pull)
POST /dataflows/{id}/started       → notifies the consumer DP (dataAddress required for pull)
POST /dataflows/{id}/suspend       (DataFlowSuspendMessage, reason)
POST /dataflows/{id}/resume        → STARTED
POST /dataflows/{id}/terminate     (DataFlowTerminateMessage, reason)
POST /dataflows/{id}/completed
GET  /dataflows/{id}/status        (DataFlowStatusResponseMessage)
PUT|DELETE /controlplanes          # CP registration: optional, but all or nothing
```
- Rules: if preparation stays in PREPARING, the data plane must answer 202 Accepted with a `Location` header pointing to the status URL; if the state moves to PREPARED, it answers 200 OK. Sending a dataAddress in a consumer-pull `prepare` causes a 400 error.
- JSON schemas: `https://w3id.org/dspace-sig/v1.0/*.schema.json`. The **endpoint-type-registry** gathers schemas that extend the DataAddress object per transfer type.
- **SDK (eclipse-dataplane-core)**: Java, Go, Rust. The .NET SDK (`dataplane-sdk-net`) is archived. There is also dsdk-facet-rs, a Rust library of building blocks for data planes.

## 7. Management API (control plane)

Base: `http://<host>:<mgmt-port>/api/management/v3` (default `web.http.management.path` is `/api/management`), with the `X-Api-Key` header when token-based auth is enabled.

```
POST /assets                       | /assets/request (query)
POST /policydefinitions            | /policydefinitions/request
POST /contractdefinitions          | /contractdefinitions/request
POST /catalog/request              # a provider's catalog
POST /contractnegotiations         | GET /contractnegotiations/{id}[/state]
POST /transferprocesses            | GET /transferprocesses/{id}[/state]
POST /transferprocesses/{id}/terminate|suspend|resume
POST /edrs/request                 | GET /edrs/{transferId}/dataaddress
```

**Minimal walkthrough (curl)**

`$MGMT` is the management base, for example `http://localhost:<mgmt-port>/api/management`. The provider DSP address uses the default protocol path `/api/protocol`.
```bash
# 1. Asset
curl -X POST $MGMT/v3/assets -H 'Content-Type: application/json' -d '{
 "@context":{"@vocab":"https://w3id.org/edc/v0.0.1/ns/"},
 "@id":"asset-1","properties":{"name":"demo"},
 "dataAddress":{"type":"HttpData","baseUrl":"https://example.com/data"}}'

# 2. Policy (open)
curl -X POST $MGMT/v3/policydefinitions -d '{
 "@context":{"@vocab":"https://w3id.org/edc/v0.0.1/ns/","odrl":"http://www.w3.org/ns/odrl/2/"},
 "@id":"open-policy","policy":{"@type":"odrl:Set","odrl:permission":[]}}'

# 3. Contract definition
curl -X POST $MGMT/v3/contractdefinitions -d '{
 "@context":{"@vocab":"https://w3id.org/edc/v0.0.1/ns/"},"@id":"cd-1",
 "accessPolicyId":"open-policy","contractPolicyId":"open-policy","assetsSelector":[]}'

# 4. Consumer side: catalog → negotiation → transfer
#    protocol: "dataspace-protocol-http:2025-1" for DSP 2025-1 ("dataspace-protocol-http" alone is DSP 0.8)
curl -X POST $MGMT/v3/catalog/request -d '{"@context":{...},
 "counterPartyAddress":"http://provider:8282/api/protocol","protocol":"dataspace-protocol-http:2025-1"}'
curl -X POST $MGMT/v3/contractnegotiations -d '{... "counterPartyAddress":..., "policy":{<offer>}}'
curl -X POST $MGMT/v3/transferprocesses -d '{... "contractId":"<agreementId>",
 "transferType":"HttpData-PULL", "counterPartyAddress":...}'
```

## 8. Runtime and extension architecture

```java
@Extension("My extension")
@Provides(MyService.class)                             // class-level only; or a @Provider method instead
public class MyExtension implements ServiceExtension {
    @Setting(key = "my.setting", defaultValue = "42")   // or @Configuration + @Settings (recent versions)
    private int value;
    @Inject private AssetIndex assetIndex;             // service injection

    @Override
    public void initialize(ServiceExtensionContext ctx) {
        ctx.registerService(MyService.class, new MyServiceImpl());
    }
}
// Registration: META-INF/services/org.eclipse.edc.spi.system.ServiceExtension
```
- Lifecycle: `initialize` → `prepare` → `start` → `shutdown` → `cleanup`.
- The runtime is **modular**: a runtime is an assembly of Gradle modules, for example via BOMs such as `controlplane-base-bom`, `dataplane-base-bom` or `controlplane-dcp-bom`.
- Main SPIs: stores (`AssetIndex`, `ContractNegotiationStore`, etc.), `Vault`, `PolicyEngine` (constraint functions), `IdentityService`, `DataPlaneSelectorService`.

## 9. Build, run and configuration

```bash
./gradlew build                    # compile + tests
./gradlew shadowJar                # fat jar of every launcher, named ${project.name}.jar
java -Dedc.fs.config=config.properties \
  -jar launchers/control-plane/control-plane-postgresql-hashicorpvault/build/libs/control-plane-postgresql-hashicorpvault.jar
# main class: org.eclipse.edc.boot.system.runtime.BaseRuntime
```
| Property | Role |
|---|---|
| `edc.participant.id` | Participant ID (often a DID) |
| `web.http.port` / `web.http.path` | Default API (default path `/api`) |
| `web.http.management.port` / `.path` | Management API (default path `/api/management`) |
| `web.http.protocol.port` / `.path` | DSP endpoint (default path `/api/protocol`) |
| `web.http.control.port` / `.path` | Control / signaling API (default path `/api/control`) |
| `edc.dsp.callback.address` | Public DSP URL |
| `web.http.management.auth.type` | Management API auth provider, `tokenbased` for an API key |
| `web.http.management.auth.key` / `.auth.key.alias` | Management API key, or its vault alias |
| `edc.iam.*`, `edc.iam.sts.*` | DCP / STS configuration |

Environment variables are written as `EDC_PARTICIPANT_ID`, `WEB_HTTP_PORT`, etc.

## 10. Dataspace TCK

- The TCK is a composable and extensible compatibility kit built on the JUnit platform. It exists for **DSP** (dsp-tck), **DCP** (dcp-tck) and **DPS** (dps-tck), with shared code in tck-common and tck-build.
- DSP test groups: `MET` (metadata), `CAT` (catalog), `CN` / `CN_C` (negotiation, with the connector under test as provider or consumer) and `TP` / `TP_C` (transfer)
- Key properties: `dataspacetck.dsp.connector.agent.id`, `dataspacetck.dsp.connector.http.url`, `dataspacetck.dsp.connector.http.base.url`, `dataspacetck.callback.address`, `dataspacetck.dsp.connector.negotiation.initiate.url`, `dataspacetck.dsp.connector.transfer.initiate.url`, `dataspacetck.dsp.default.wait`
- Per-test seeding: `CAT_01_01_DATASETID=...`, `CN_01_01_OFFERID=...`, `TP_01_01_AGREEMENTID=...`, `TP_01_01_FORMAT=...`

```bash
# Docker
docker run --rm --add-host "host.docker.internal:host-gateway" -p 8080:8080 \
  --mount type=bind,source=./tck.properties,target=/etc/tck/config.properties \
  eclipsedataspacetck/dsp-tck-runtime:latest

# Command line
./gradlew shadowJar
java -jar dsp/dsp-tck/build/libs/dsp-tck-runtime.jar -config config/tck/sample.tck.properties
./gradlew genTestPlan        # generates build/testplan.md
```
- It can also be run from JUnit (`TckRuntime.Builder` with `DspSystemLauncher`) or with TestContainers (`TckContainer`).

## 11. How this repository differs

This repository pins EDC `0.15.0` (`gradle/libs.versions.toml`). The points below were checked against the EDC 0.15.0 source jars and this repository's code. They describe where the deployed runtime differs from the spec-level description above.

**DCP scope alias**
- Section 5 shows the scope `org.eclipse.edc.vc.type:MembershipCredential:read`. EONA-X does not emit that alias by default.
- The setting `dse.dcp.scope.alias` selects the single alias a runtime puts in its presentation-query scopes. Accepted values are the alias strings themselves, case-insensitive:

| Value | Meaning |
|---|---|
| `org.eclipse.dse.vc.type` | Legacy EONA-X alias. Default when the setting is not set. |
| `org.eclipse.dspace.dcp.vc.type` | DCP 1.0 standard alias (IdentityHub 0.18 default). |
| `org.eclipse.edc.vc.type` | Upstream IdentityHub 0.15 default alias. |

- Exactly one alias is emitted. An identity hub rejects the whole query if any scope has an alias it does not know.
- Switch to `org.eclipse.dspace.dcp.vc.type` only once every EONA-X identity hub accepts it (eona-x/backlog#1037). Otherwise EONA-X participants stop understanding each other.
- Any other value fails the runtime at startup.
- The default scope requested is `<alias>:VerifiableCredential:read`.
- Proof: `spi/common-spi/src/main/java/org/eclipse/edc/spi/core/VcTypeScopeAlias.java`, `CoreConstants.DSE_VC_TYPE_SCOPE_ALIAS_SETTING`, `CoreConstants.readAllCredentialsScopes`, `extensions/common/policies/src/main/java/org/eclipse/dse/iam/core/IatpPatchExtension.java`.

**Data plane signaling**
- Section 6 describes the DPS spec (`/signaling/v1`). EDC 0.15.0 does not implement it. It ships its own signaling API under `/v1/dataflows`:

```
POST /v1/dataflows                 # start or prepare (dispatched on the message)
POST /v1/dataflows/prepare
POST /v1/dataflows/start
POST /v1/dataflows/{id}/start
GET  /v1/dataflows/{id}/state
POST /v1/dataflows/{id}/terminate
POST /v1/dataflows/{id}/suspend
GET  /v1/dataflows/check
```
- There is no `resume`, `started`, `completed`, `status` or `controlplanes` endpoint.
- Proof: `org.eclipse.edc.connector.dataplane.api.controller.v1.DataPlaneSignalingApiController`.

**State machines**
- Section 4 lists DSP states only. EDC also tracks internal states, for example `REQUESTING`, `AGREEING`, `VERIFYING` for negotiations, and `PROVISIONING`, `STARTUP_REQUESTED`, `DEPROVISIONED` for transfers. The Management API `/{id}/state` endpoints return these EDC states.
- A negotiation is not strictly linear. When the provider initiates, it starts at `OFFERED`.
- Proof: `org.eclipse.edc.connector.controlplane.contract.spi.types.negotiation.ContractNegotiationStates`, `org.eclipse.edc.connector.controlplane.transfer.spi.types.TransferProcessStates`.

**DSP negotiation endpoints**
- Besides `POST /negotiations/request` (consumer-initiated), EDC also exposes `POST /negotiations/offers` for a provider-initiated negotiation.
- Proof: `org.eclipse.edc.protocol.dsp.negotiation.http.api.controller.BaseDspNegotiationApiController` (`INITIAL_CONTRACT_OFFERS`).

**Where the core managers live**
- `TransferProcessManager`, `ProvisionManager` and `DataFlowManager` (section 3) are interfaces in `transfer-spi`, under `org.eclipse.edc.connector.controlplane.transfer.spi`. The `core/` modules hold their implementations.

## 12. Useful links

- EDC documentation: https://eclipse-edc.github.io
- DSP spec: https://eclipse-dataspace-protocol-base.github.io/DataspaceProtocol/
- DCP spec: https://eclipse-dataspace-dcp.github.io/decentralized-claims-protocol/
- DPS spec: https://eclipse-dataplane-signaling.github.io/dataplane-signaling
- Getting started: the [Samples](https://github.com/eclipse-edc/Samples) and [MinimumViableDataspace](https://github.com/eclipse-dataspace-hub/MinimumViableDataspace) repositories, and the EDC Discord

Sources:
- [eclipse-edc](https://github.com/eclipse-edc) · [eclipse-edc repositories](https://github.com/orgs/eclipse-edc/repositories?type=all) · [Connector](https://github.com/eclipse-edc/Connector)
- [eclipse-dataspace-protocol-base](https://github.com/eclipse-dataspace-protocol-base) · [DataspaceProtocol](https://github.com/eclipse-dataspace-protocol-base/DataspaceProtocol)
- [eclipse-dataplane-signaling](https://github.com/eclipse-dataplane-signaling) · [dataplane-signaling](https://github.com/eclipse-dataplane-signaling/dataplane-signaling) · [Data plane OpenAPI](https://github.com/eclipse-dataplane-signaling/dataplane-signaling/blob/main/signaling-data-plane-openapi.yaml) · [DPS spec 1.0-RC4](https://eclipse-dataplane-signaling.github.io/dataplane-signaling/HEAD)
- [eclipse-dataplane-core](https://github.com/eclipse-dataplane-core)
- [eclipse-dataspacetck](https://github.com/eclipse-dataspacetck) · [dsp-tck](https://github.com/eclipse-dataspacetck/dsp-tck)
- [DCP spec v1.0.1](https://eclipse-dataspace-dcp.github.io/decentralized-claims-protocol/v1.0.1/) · [DCP project](https://projects.eclipse.org/projects/technology.dataspace-dcp) · [DCP proposal](https://projects.eclipse.org/node/29583)
