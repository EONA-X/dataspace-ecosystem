# Data Plane Public API v2

EDC data-plane extensions that expose the HTTP proxy API used to transfer data on a pull. The same controller, `DataPlanePublicApiV2Controller`, serves two roles depending on the extension that registers it.

## Table of Contents

- [Overview](#overview)
- [Reference](#reference)
- [Why `DataPlanePublicApiV2Controller` Uses `StreamingOutput`](#why-dataplanepublicapiv2controller-uses-streamingoutput)
- [How a Request Is Served](#how-a-request-is-served)
- [Agreement Id Resolution](#agreement-id-resolution)
- [Testing](#testing)

## Overview

| Extension | Web context | Role | Authorization service | Agreement id resolver |
|---|---|---|---|---|
| `DataPlanePublicApiV2Extension` | `public` | Provider data plane. Called by consumers with a provider-issued JWT. | EDC `DataPlaneAuthorizationService` | `AccessTokenAgreementIdResolver` (JWT claim `agreement_id`) |
| `DataPlaneProxyApiExtension` | `data` | Consumer data plane. Called by the consumer's applications with an agreement id. | `ConsumerDataPlaneAuthorizationService` (EDR store lookup) | `Optional::of` (the token is the agreement id) |

`DataPlanePublicApiV2Extension` logs a deprecation warning at startup, and its `web.http.public.port` and `web.http.public.path` settings are annotated `@Deprecated(since = "0.12.0")`. An alternative HTTP proxy implementation can be provided by adopters.

## Reference

| Setting | Default | Extension | Meaning |
|---|---|---|---|
| `web.http.public.port` | `8185` | public | Port of the `public` context (deprecated since 0.12.0). |
| `web.http.public.path` | `/api/public` | public | Path of the `public` context (deprecated since 0.12.0). |
| `edc.dataplane.api.public.baseurl` | `http://<hostname>:<port><path>` | public | Public endpoint advertised in the data address. A warning is logged if it is not set. |
| `edc.dataplane.api.public.response.baseurl` | none | public | Optional response channel endpoint. |
| `web.http.data.port` | `8282` | proxy | Port of the `data` context. |
| `web.http.data.path` | `/api/data` | proxy | Path of the `data` context. |
| `edc.dpf.dataplane.consumer.gateway.thread.pool` | `5` | proxy | Thread pool size of the consumer data API. |

The thread pool of the `public` context is fixed at 10 and is not configurable.

Responses of the controller:

| Status | Cause |
|---|---|
| 200 | Data streamed from the source. |
| 401 | Missing `Authorization` header. |
| 403 | `authorize()` failed (token invalid, expired, or no matching EDR). |
| 500 | The pipeline transfer failed or threw. |

Request headers added to the provider call by `ConsumerDataPlaneAuthorizationService`:

- `Authorization`: the access token from the EDR.
- `Contract-Id`: the agreement id. Informational only: the billing publisher does not read it (see [Agreement Id Resolution](#agreement-id-resolution)).

## Why `DataPlanePublicApiV2Controller` Uses `StreamingOutput`

The public data-plane transfers data from an external source (SFTP, HTTP, etc.) to the consumer; the size is often unknown ahead of time and can be large. `DataPlanePublicApiV2Controller` returns `Response.ok(streamingOutput)` where `streamingOutput` writes directly to the outgoing HTTP `OutputStream` as `AsyncStreamingDataSink` produces chunks from `PipelineService.transfer`. There is no full-body buffering on the data plane.

A `byte[]`/`String` entity would require materializing the entire body before returning: OOM risk on large files, and no bytes reach the client until the whole transfer from the source finishes. `StreamingOutput` combined with `@Suspended AsyncResponse` is Jersey's standard async pattern here: the request thread is freed early, and the actual write happens later, whenever the source has data ready.

This is also why the response size is measured at serialization time by the billing publisher (see [`data-plane-data-consumption-metrics`](../data-plane-data-consumption-metrics/README.md)).

## How a Request Is Served

1. The controller reads the `Authorization` header. If absent, it answers 401.
2. `authorizationService.authorize(token, requestData)` validates the token and returns the source `DataAddress`. On failure, it answers 403.
3. The agreement id resolver derives the billed agreement id from the same token. If it returns a value, the controller sets it as the request property `billing.resolvedAgreementId`. If it returns nothing, the request continues: access was already granted, only billing is skipped.
4. `DataFlowRequestSupplier` builds a `DataFlowStartMessage` (flow type `PULL`, destination `AsyncStreamingDataSink`).
5. `PipelineService.transfer` streams the source data back through the sink.

## Agreement Id Resolution

The controller receives a `Function<String, Optional<String>> agreementIdResolver` so that it does not need to know whether the token is a JWT or an agreement id:

- `AccessTokenAgreementIdResolver` decodes the token with `DataPlaneAccessTokenService.resolve(...)` and returns its `agreement_id` entry, only if it is a `String`. It returns empty if the token cannot be resolved or has no such entry.
- `Optional::of` is used on the `data` context, where the token is the agreement id already validated by `ConsumerDataPlaneAuthorizationService`.

Why the id is derived this way and not read from a request header is explained in [`data-plane-data-consumption-metrics`](../data-plane-data-consumption-metrics/README.md#why-the-agreement-id-is-derived-server-side). The property name is defined in `BillingRequestProperties` (`spi/telemetry-agent-spi`).

## Testing

```
./gradlew :extensions:data-plane:data-plane-public-api-v2:test
```

`DataPlanePublicApiV2ControllerTest` covers the controller, including the request property set by the resolver and the case where the resolver returns nothing. `AccessTokenAgreementIdResolverTest` covers the JWT resolver. The controller tests are `@ApiTest`, enabled with `-DrunAllTests=true`.
