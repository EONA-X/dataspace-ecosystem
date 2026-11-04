# DSP endpoint resolution & EDR storage

Date: 2026-09-09

## Starting question

How does the consumer know where to hit for DSP negotiation, and why
does a request on `/data` (with a `contractId`) return a response from
the provider?

## 1. Resolving the protocol (DSP) endpoint

A participant's DSP endpoint is **not** configured via
`edc.dataplane.api.public.baseurl` (that one is the *data plane*'s
public endpoint, not the DSP protocol endpoint). It comes from the
participant's **DID document**.

Code: `extensions/federated-catalog/participant-registry-node-directory/
src/main/java/org/eclipse/edc/catalog/directory/ParticipantToTargetNodeResolver.java`

```java
protected static final String DSP_MESSAGING_TYPE = "DSPMessaging";
...
didDocument.getService().stream()
    .filter(service -> service.getType().equals(DSP_MESSAGING_TYPE))
    .findFirst()
    .map(service -> Result.success(service.getServiceEndpoint()));
```

Flow:

1. Counterparty is identified by its DID (e.g.
   `did:web:apim.dataspace.eona-x.org:eonax:cp:did`).
2. `DidResolverRegistry.resolve(did)` resolves the `did:web` by
   fetching the corresponding `did.json`.
3. The code filters `service.type == "DSPMessaging"` and takes its
   `serviceEndpoint`.
4. This URL becomes the target for all protocol calls (catalog
   request, contract negotiation, etc).

Sample DID document, relevant entry:

```json
{
  "id": "dsp-url",
  "type": "DSPMessaging",
  "serviceEndpoint": "https://apim.dataspace.eona-x.org/eonax/cp/dsp"
}
```

## 2. Why `/data` returns the provider's response

`DataPlanePublicApiV2Controller` (`extensions/data-plane/data-plane-public-api-v2/
src/main/java/org/eclipse/edc/dse/dataplane/api/controller/DataPlanePublicApiV2Controller.java`)
is deployed on **both** sides (consumer and provider data plane
runtimes), same code, different `DataPlaneAuthorizationService`
implementation injected per side. It's a two-hop proxy chain, not a
single call:

```java
@Path("{any:.*}")
...
private void handle(ContainerRequestContext requestContext, AsyncResponse response) {
    var token = contextApi.headers().get(HttpHeaders.AUTHORIZATION);
    var sourceDataAddress = authorizationService.authorize(token, buildRequestData(requestContext));
    var startMessage = requestSupplier.apply(contextApi, sourceDataAddress.getContent());
    processRequest(startMessage, response);
}
```

```
consumer client
  Authorization: <contractId>
  → /consumer/dp/data          (consumer's data plane, same controller code)
      ConsumerDataPlaneAuthorizationService.authorize(token=contractId, ...)
  → /provider/dp/public         (provider's data plane, real EDR endpoint)
      (real DataPlaneAuthorizationService).authorize(EDR token, ...)
  → provider backend (S3/HTTP/whatever)
```

Response streams back through the same chain in reverse. The client
never talks to the real backend, and never even holds the real EDR
token — see below.

### a. Consumer side: `ConsumerDataPlaneAuthorizationService`

`extensions/data-plane/data-plane-public-api-v2/src/main/java/
org/eclipse/edc/dse/dataplane/api/ConsumerDataPlaneAuthorizationService.java`

The token the client sends to `/consumer/dp/data` is the
**`contractId`**, not the EDR token:

```java
var criterion = new Criterion(EndpointDataReferenceEntry.AGREEMENT_ID, "=", token);
...
var transferProcessId = ...
    .map(EndpointDataReferenceEntry::getTransferProcessId)
    .orElseThrow();

return edrStore.resolveByTransferProcess(transferProcessId)
        .map(addr -> toHttpDataAddress(addr, token));
```

```java
private DataAddress toHttpDataAddress(DataAddress edr, String token) {
    return HttpDataAddress.Builder.newInstance()
            .baseUrl(edr.getStringProperty(EDR_ENDPOINT))      // provider's real public endpoint
            .authKey(EDR_AUTH_KEY)                              // "Authorization"
            .authCode(edr.getStringProperty(EDR_AUTH_CODE))     // the real EDR token
            .addAdditionalHeader(CONTRACT_ID_HEADER, token)
            .proxyPath(Boolean.TRUE.toString())
            .proxyQueryParams(Boolean.TRUE.toString())
            .proxyBody(Boolean.TRUE.toString())
            .proxyMethod(Boolean.TRUE.toString())
            .build();
}
```

So: `contractId` → lookup EDR entry by `AGREEMENT_ID` → resolve stored
EDR (provider endpoint + real auth code) → build an `HttpDataAddress`
pointing at the provider's public endpoint, with the real EDR token
attached, and full proxying enabled (path/query/body/method). This
becomes the `sourceDataAddress` for `pipelineService.transfer` on the
consumer side — which forwards the request to the provider.

### b. Provider side: real `DataPlaneAuthorizationService`

Same controller, but here the token really is the EDR access token.
`authorize(token, ...)` validates it and resolves the actual backend
source (S3, HTTP, etc). `pipelineService.transfer(...)` fetches from
that source and streams the result back — down through the consumer
proxy, back to the client.

### Why two hops

The consumer-side hop means the end client only ever needs the
`contractId` — it never sees or stores the real EDR access token. The
consumer connector is the one holding/looking up the EDR and injecting
the real credential on the second hop.

## 3. EDR lifecycle

### a. Generating the public URL (provider side)

`DataPlanePublicApiV2Extension.java`, at runtime startup:

```java
@Setting(key = "edc.dataplane.api.public.baseurl", ...)
private String publicBaseUrl;
...
var endpoint = Endpoint.url(publicBaseUrl);
generatorService.addGeneratorFunction("HttpData", dataAddress -> endpoint);
```

This only registers a generator function — not yet tied to any
specific transfer.

When the provider's control plane triggers the data plane for a given
transfer (transition to **STARTING**, sending `DataFlowStartMessage`),
`PublicEndpointGeneratorService.generateFor(...)` invokes that
function and produces the concrete `Endpoint` (`publicBaseUrl` + any
path). That endpoint is placed into the `DataAddress`/EDR returned to
the provider control plane, which sends it to the consumer via
`TransferStartMessage`.

### b. Storing the EDR (consumer side)

Class (upstream Eclipse EDC dependency):
`EndpointDataReferenceStoreReceiver`
(`extensions/control-plane/edr/edr-store-receiver`).

It's an `EventSubscriber` listening for `TransferProcessStarted`. When
the consumer's transfer process reaches **STARTED** (i.e. the
provider's `TransferStartMessage`, EDR included, has been received):

```java
EndpointDataReferenceEntry.Builder.newInstance()
    .transferProcessId(...)
    .contractNegotiationId(contractNegotiationId)
    .providerId(providerId)
    .agreementId(transferProcessStarted.getContractId())
    .participantContextId(transferProcessStarted.getParticipantContextId())
    .build();
```

The entry (metadata) is persisted via `EndpointDataReferenceStore`
(SQL implementation: `edr-index-sql`); the full token/EDR usually goes
to the Vault instead of sitting in the DB in clear text.

### Sequence: EDR generation & storage

```mermaid
sequenceDiagram
    participant CCP as Consumer control plane
    participant PCP as Provider control plane
    participant PDP as Provider data plane

    Note over PDP: extension init: publicBaseUrl = config "edc.dataplane.api.public.baseurl"<br/>generatorService.addGeneratorFunction("HttpData", dataAddress -> Endpoint.url(publicBaseUrl))

    CCP->>PCP: TransferRequestMessage (contractId)
    PCP->>PCP: transfer process -> STARTING
    PCP->>PDP: DataFlowStartMessage
    PDP->>PDP: PublicEndpointGeneratorService.generateFor(...)<br/>-> Endpoint(publicBaseUrl)
    PDP-->>PCP: DataAddress / EDR (endpoint = publicBaseUrl, auth token)
    PCP->>CCP: TransferStartMessage (EDR included)
    CCP->>CCP: transfer process -> STARTED<br/>fires TransferProcessStarted event
    CCP->>CCP: EndpointDataReferenceStoreReceiver.on(TransferProcessStarted)<br/>-> EndpointDataReferenceEntry(agreementId=contractId, ...)
    CCP->>CCP: edrStore.save(entry) [SQL] + token to Vault
```

### Sequence: EDR consumption (double-hop proxy)

```mermaid
sequenceDiagram
    participant Client as Consumer client
    participant CDP as Consumer data plane<br/>(/consumer/dp/*)
    participant PDP as Provider data plane<br/>(/provider/dp/public)
    participant Backend as Provider backend<br/>(S3/HTTP/...)

    Client->>CDP: GET /data<br/>Authorization: contractId
    CDP->>CDP: ConsumerDataPlaneAuthorizationService.authorize(contractId)
    CDP->>CDP: edrStore.query(AGREEMENT_ID=contractId)<br/>-> transferProcessId
    CDP->>CDP: edrStore.resolveByTransferProcess(...)<br/>-> real EDR (endpoint + authCode)
    CDP->>CDP: toHttpDataAddress: baseUrl=edr.endpoint (= provider's publicBaseUrl),<br/>authCode=real EDR token, proxy*=true
    CDP->>PDP: forwarded request to publicBaseUrl<br/>Authorization: EDR token
    PDP->>PDP: authorizationService.authorize(EDR token)<br/>-> real source DataAddress
    PDP->>Backend: fetch data
    Backend-->>PDP: data
    PDP-->>CDP: streamed response
    CDP-->>Client: streamed response
```

### Timeline summary

| Step | Where | When |
|---|---|---|
| Register the public URL generator function | Provider | Runtime startup (extension init) |
| Resolve the concrete public URL for THIS transfer | Provider | Transfer process → STARTING (DataFlowStartMessage) |
| Send the EDR to the consumer | Provider → Consumer | TransferStartMessage |
| Store the EDR | Consumer | Transfer process → STARTED (TransferProcessStarted event) |
| Consumer calls the public endpoint with the EDR token | Consumer → Provider (data plane) | On demand, as long as the EDR is valid |
