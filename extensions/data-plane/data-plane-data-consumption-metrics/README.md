# Data Consumption Metrics

EDC data-plane extension that records, per agreement, the HTTP status and response size of every billable request served through the data-plane HTTP contexts `public` (provider data plane) and `data` (consumer data plane).

## Table of Contents

- [Overview](#overview)
- [Reference](#reference)
- [Why the Agreement Id Is Derived Server-Side](#why-the-agreement-id-is-derived-server-side)
- [How It Works](#how-it-works)
- [How Jersey Actually Calls the Interceptor](#how-jersey-actually-calls-the-interceptor)
- [How to Check That a Request Is Billed](#how-to-check-that-a-request-is-billed)
- [Testing](#testing)

## Overview

`DataConsumptionMetricsPublisher` is registered as a JAX-RS provider by `BillingConsumptionMetricsExtension` on two web contexts, using the context names `"public"` and `"data"`:

- `public`: the provider data plane, called by consumers with a provider-issued access token.
- `data`: the consumer data plane, called by the consumer's own applications.

For every response that has a resolved agreement id, it builds a `DataConsumptionRecord` (agreement id as `contractId`, status code, response size, trace context, participant id, timestamp) and hands it to `TelemetryRecordStore`. A response without a resolved agreement id is not recorded.

The public-api controller that serves these contexts is documented in [`data-plane-public-api-v2`](../data-plane-public-api-v2/README.md).

## Reference

Names are defined once in `BillingRequestProperties` (`spi/telemetry-agent-spi`).

| Name | Kind | Set by | Read by | Meaning |
|---|---|---|---|---|
| `billing.resolvedAgreementId` | request property | data-plane controller | `filter()` | The only source of the billed agreement id. |
| `billing.contractId` | request property | `filter()` | `aroundWriteTo()` | Agreement id carried to the serialization step. |
| `billing.traceContext` | request property | `filter()` | `aroundWriteTo()` | Trace context captured at response time. |
| `billing.status` | request property | `filter()` | `aroundWriteTo()` | HTTP status of the response. |
| `traceparent` | key of the trace context | telemetry | record | Logged with each publication. |

| Setting | Default | Meaning |
|---|---|---|
| `edc.participant.id` | `anonymous` | Written as `participantId` in every record. |

Behavior when no agreement id was resolved:

| Response status | Log level | Record saved |
|---|---|---|
| 2xx | `warning` | no |
| anything else (401, 403, 500, ...) | `debug` | no |

Each published record is also logged at `debug`.

## Why the Agreement Id Is Derived Server-Side

The publisher never reads the `Contract-Id` request header. That header is chosen by the caller:

- a caller that omits it would receive data without being billed (the fail-open of #1048, hit by every non-DSE consumer, which never sends it);
- a caller that forges it could have its consumption billed to another agreement.

Instead, the data-plane controller derives the agreement id from the token it has just validated and sets it as the request property `billing.resolvedAgreementId`. How it is derived depends on the context:

- `public` (provider): the token is a JWT issued by the provider. The id is its `agreement_id` claim.
- `data` (consumer): the token is the agreement id itself, already validated by the EDR store lookup. It is used as is.

The `Contract-Id` header is still sent by the consumer data plane to the provider, but it is informational only and is not read for billing.

If the token carries no `agreement_id`, access is still granted (it was validated by the authorization service) and billing is skipped with a `warning`, so the gap is visible in the logs.

## How It Works

`DataConsumptionMetricsPublisher` implements both `ContainerResponseFilter` and `jakarta.ws.rs.ext.WriterInterceptor`.

`filter()` runs first, before the response body is serialized. It reads `billing.resolvedAgreementId`. If the property is missing or is not a `String`, it logs (see [Reference](#reference)) and returns without throwing: this filter runs on every response, including error responses, and throwing would replace an already-built response with a 500. Otherwise it either:
- publishes immediately with size `0` for bodyless responses (`entity == null`);
- stashes the agreement id, `traceContext` and `status` as request properties for `aroundWriteTo` to read. `WriterInterceptorContext` and `ContainerRequestContext` share the same underlying property store for a given request.

`aroundWriteTo()` runs at the actual serialization boundary, after the `MessageBodyWriter` for the entity's type has been resolved but before it writes anything, whether that writer is `StreamingOutputProvider`, a `byte[]`/`String` provider, or a Jackson `MessageBodyWriter` for a POJO:

```java
@Override
public void aroundWriteTo(WriterInterceptorContext context) throws IOException, WebApplicationException {
    var countingOutput = new CountingOutputStream(context.getOutputStream());
    context.setOutputStream(countingOutput);
    try {
        context.proceed();
    } finally {
        var contractId = (String) context.getProperty(CONTRACT_ID_PROPERTY);
        // filter() only sets these properties once it has resolved an agreement id
        if (contractId != null) {
            var traceContext = (Map<String, String>) context.getProperty(TRACE_CONTEXT_PROPERTY);
            var status = (int) context.getProperty(STATUS_PROPERTY);
            publish(contractId, countingOutput.getCount(), status, traceContext);
        }
    }
}
```

`CountingOutputStream` counts the exact bytes written to the wire, with no type-specific branching. One mechanism is correct for every entity type Jersey can write.

## How Jersey Actually Calls the Interceptor

This project runs Jersey 3.1.10 (`gradle/libs.versions.toml`). Confirmed by disassembling `jersey-common-3.1.10.jar`:

- `org.glassfish.jersey.message.internal.MessageBodyFactory#writeTo` instantiates `WriterInterceptorExecutor` with the resolved `MessageBodyWriter`, the raw `OutputStream`, and the ordered list of `WriterInterceptor`s, then calls `proceed()` on it.
- `WriterInterceptorExecutor` **is** the `WriterInterceptorContext` passed to each interceptor's `aroundWriteTo`. Each `proceed()` call advances to the next interceptor; the last one invokes the resolved `MessageBodyWriter.writeTo(entity, ..., outputStream)`.
- For a `StreamingOutput` entity (the type used by `DataPlanePublicApiV2Controller` for real transfers), that `MessageBodyWriter` (Jersey's built-in `StreamingOutputProvider`) does nothing more than `entity.write(outputStream)`. It runs the resource's lambda directly against whatever `OutputStream` the last interceptor installed via `context.setOutputStream(...)`.

So wrapping the stream in `aroundWriteTo` is the mechanism Jersey itself uses to let interceptors observe or transform the exact bytes about to be written, before any provider touches them. It is not a workaround.

## How to Check That a Request Is Billed

1. Call the provider `public` context with a valid provider-issued access token. A plain HTTP client is enough: no `Contract-Id` header is needed.
2. Check that a `DataConsumptionRecord` with the token's agreement id as `contractId` reaches `TelemetryRecordStore`. At `debug` level, the log line `[BillingConsumptionMetrics] contractId=... status=... responseSize=...` shows each publication.
3. If a 2xx response is served but nothing is recorded, look for the warning `no resolved agreement id on this response`. It means the access token has no `agreement_id` claim (or no String one), or the token could not be decoded.

## Testing

`DataConsumptionMetricsPublisherTest` exercises `filter()` and `aroundWriteTo()` independently, without a running Jersey server:

- `filter()` tests stub `ContainerRequestContext`/`ContainerResponseContext` directly and assert what gets published immediately (`entity == null`) versus deferred (`setProperty` calls, no `save()` yet). They also cover a missing or non-String agreement id, the `warning` versus `debug` log level, and that the `Contract-Id` header is never read.
- `aroundWriteTo()` tests mock a bare `WriterInterceptorContext`: `getProperty(...)` returns the values `filter()` would have stored, `getEntity()` returns a real `StreamingOutput`, and `proceed()` is stubbed to call `entity.write(...)` against whatever `OutputStream` was captured from `setOutputStream(...)`. This reproduces what `WriterInterceptorExecutor` does internally, so the recorded `responseSize` is checked against genuinely different, in some cases randomized, payload sizes.

Run them with:

```
./gradlew :extensions:data-plane:data-plane-data-consumption-metrics:test
```
