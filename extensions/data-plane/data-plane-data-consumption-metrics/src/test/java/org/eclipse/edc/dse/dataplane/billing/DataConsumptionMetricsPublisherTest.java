package org.eclipse.edc.dse.dataplane.billing;

import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.core.StreamingOutput;
import jakarta.ws.rs.ext.WriterInterceptorContext;
import org.eclipse.dse.edc.spi.telemetryagent.DataConsumptionRecord;
import org.eclipse.dse.edc.spi.telemetryagent.TelemetryRecordStore;
import org.eclipse.edc.spi.monitor.Monitor;
import org.eclipse.edc.spi.result.StoreResult;
import org.eclipse.edc.spi.telemetry.Telemetry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.io.IOException;
import java.io.OutputStream;
import java.util.HashMap;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.dse.edc.spi.telemetryagent.BillingRequestProperties.CONTRACT_ID_PROPERTY;
import static org.eclipse.dse.edc.spi.telemetryagent.BillingRequestProperties.RESOLVED_AGREEMENT_ID_PROPERTY;
import static org.eclipse.dse.edc.spi.telemetryagent.BillingRequestProperties.STATUS_PROPERTY;
import static org.eclipse.dse.edc.spi.telemetryagent.BillingRequestProperties.TRACE_CONTEXT_PROPERTY;
import static org.eclipse.dse.edc.spi.telemetryagent.BillingRequestProperties.TRACE_PARENT_HEADER;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DataConsumptionMetricsPublisherTest {

    private static final String PARTICIPANT_ID = "did:web:" + UUID.randomUUID();

    private final ContainerRequestContext requestContext = mock();
    private final TelemetryRecordStore telemetryRecordStore = mock();
    private final Telemetry telemetry = mock();
    private final ContainerResponseContext responseContext = mock();

    private final Monitor monitor = mock();

    private final DataConsumptionMetricsPublisher publisher = new DataConsumptionMetricsPublisher(telemetryRecordStore, monitor, telemetry, PARTICIPANT_ID);

    @BeforeEach
    void storeAcceptsRecords() {
        when(telemetryRecordStore.save(any())).thenReturn(StoreResult.success());
    }

    @Test
    void filter_storeRefusesTheRecord_logsWarningAndKeepsServingTheResponse() {
        when(responseContext.getEntity()).thenReturn(null);
        when(responseContext.getStatus()).thenReturn(200);
        when(requestContext.getProperty(RESOLVED_AGREEMENT_ID_PROPERTY)).thenReturn("contract-123");
        when(telemetry.getCurrentTraceContext()).thenReturn(new HashMap<>());
        when(telemetryRecordStore.save(any())).thenReturn(StoreResult.alreadyLeased("leased by another runtime"));

        publisher.filter(requestContext, responseContext);

        verify(monitor).warning(contains("leased by another runtime"));
    }

    @Test
    void filter_noEntity_publishesImmediatelyWithZeroSize() {
        var contractId = "contract-123";
        var traceContext = new HashMap<String, String>();
        traceContext.put(TRACE_PARENT_HEADER, "12345");
        when(responseContext.getEntity()).thenReturn(null);
        when(responseContext.getStatus()).thenReturn(400);
        when(requestContext.getProperty(RESOLVED_AGREEMENT_ID_PROPERTY)).thenReturn(contractId);
        when(telemetry.getCurrentTraceContext()).thenReturn(traceContext);

        publisher.filter(requestContext, responseContext);

        var recordCaptor = ArgumentCaptor.forClass(DataConsumptionRecord.class);
        verify(telemetryRecordStore, times(1)).save(recordCaptor.capture());
        var record = recordCaptor.getValue();

        assertThat(record.getContractId()).isEqualTo(contractId);
        assertThat(record.getResponseSize()).isEqualTo(0);
        assertThat(record.getTraceContext()).isEqualTo(traceContext);
        assertThat(record.getParticipantId()).isEqualTo(PARTICIPANT_ID);
        assertThat(record.getResponseStatusCode()).isEqualTo(400);
    }

    @Test
    void filter_withEntity_doesNotPublishYet() {
        var traceContext = new HashMap<String, String>();
        traceContext.put(TRACE_PARENT_HEADER, "12345");
        when(responseContext.getEntity()).thenReturn("response-entity");
        when(responseContext.getStatus()).thenReturn(200);
        when(requestContext.getProperty(RESOLVED_AGREEMENT_ID_PROPERTY)).thenReturn("contract-123");
        when(telemetry.getCurrentTraceContext()).thenReturn(traceContext);

        publisher.filter(requestContext, responseContext);

        // real size only known once JAX-RS actually serializes the body -- see aroundWriteTo
        verify(telemetryRecordStore, never()).save(any());
    }

    @Test
    void filter_withEntity_storesContextForAroundWriteTo() {
        var contractId = "contract-123";
        var traceContext = new HashMap<String, String>();
        traceContext.put(TRACE_PARENT_HEADER, "12345");
        when(responseContext.getEntity()).thenReturn("response-entity");
        when(responseContext.getStatus()).thenReturn(200);
        when(requestContext.getProperty(RESOLVED_AGREEMENT_ID_PROPERTY)).thenReturn(contractId);
        when(telemetry.getCurrentTraceContext()).thenReturn(traceContext);

        publisher.filter(requestContext, responseContext);

        verify(requestContext).setProperty(eq(CONTRACT_ID_PROPERTY), eq(contractId));
        verify(requestContext).setProperty(eq(TRACE_CONTEXT_PROPERTY), eq(traceContext));
        verify(requestContext).setProperty(eq(STATUS_PROPERTY), eq(200));
    }

    @Test
    void filter_noResolvedAgreementId_error_skipsBillingWithoutThrowing() {
        // A request rejected before a contract was ever resolved (missing/invalid auth, bad
        // input, ...) has no resolved agreement id -- this filter runs on every response,
        // including those, and must not clobber an already-built error response (e.g. a
        // clean 401) with a 500 of its own.
        when(responseContext.getEntity()).thenReturn("response-entity");
        when(responseContext.getStatus()).thenReturn(401);
        when(requestContext.getProperty(RESOLVED_AGREEMENT_ID_PROPERTY)).thenReturn(null);

        publisher.filter(requestContext, responseContext);

        verify(telemetryRecordStore, never()).save(any());
        verify(requestContext, never()).setProperty(any(), any());
        verify(monitor, never()).warning(anyString());
    }

    @Test
    void filter_noResolvedAgreementId_success_warnsBecauseItFailsOpen() {
        when(responseContext.getEntity()).thenReturn("response-entity");
        when(responseContext.getStatus()).thenReturn(200);
        when(requestContext.getProperty(RESOLVED_AGREEMENT_ID_PROPERTY)).thenReturn(null);

        publisher.filter(requestContext, responseContext);

        verify(telemetryRecordStore, never()).save(any());
        verify(monitor).warning(anyString());
    }

    @Test
    void filter_resolvedAgreementIdPresent_billsWithResolvedValue() {
        // Non-DSE consumer shape: no Contract-Id header, only the resolved property.
        var resolvedAgreementId = "agreement-123";
        var traceContext = new HashMap<String, String>();
        traceContext.put(TRACE_PARENT_HEADER, "12345");
        when(responseContext.getEntity()).thenReturn(null);
        when(responseContext.getStatus()).thenReturn(200);
        when(requestContext.getProperty(RESOLVED_AGREEMENT_ID_PROPERTY)).thenReturn(resolvedAgreementId);
        when(telemetry.getCurrentTraceContext()).thenReturn(traceContext);

        publisher.filter(requestContext, responseContext);

        var recordCaptor = ArgumentCaptor.forClass(DataConsumptionRecord.class);
        verify(telemetryRecordStore, times(1)).save(recordCaptor.capture());
        assertThat(recordCaptor.getValue().getContractId()).isEqualTo(resolvedAgreementId);
    }

    @Test
    void filter_clientSuppliedContractIdHeader_isNeverUsedForBilling() {
        // The client chooses this header: it must neither bill nor override the resolved value.
        when(responseContext.getEntity()).thenReturn(null);
        when(responseContext.getStatus()).thenReturn(200);
        when(requestContext.getProperty(RESOLVED_AGREEMENT_ID_PROPERTY)).thenReturn(null);
        when(requestContext.getHeaderString("Contract-Id")).thenReturn("contract-from-header");

        publisher.filter(requestContext, responseContext);

        verify(telemetryRecordStore, never()).save(any());
        verify(requestContext, never()).getHeaderString(any());
    }

    @Test
    void filter_nonStringResolvedAgreementId_skipsBillingWithoutThrowing() {
        // A ClassCastException here would turn a 200 into a 500.
        when(responseContext.getEntity()).thenReturn("response-entity");
        when(responseContext.getStatus()).thenReturn(200);
        when(requestContext.getProperty(RESOLVED_AGREEMENT_ID_PROPERTY)).thenReturn(42);

        publisher.filter(requestContext, responseContext);

        verify(telemetryRecordStore, never()).save(any());
    }

    @Test
    void aroundWriteTo_publishesRecordWithActualByteCountWritten() throws IOException {
        var contractId = "contract-123";
        var traceContext = new HashMap<String, String>();
        traceContext.put(TRACE_PARENT_HEADER, "12345");
        var payload = "response-entity".getBytes();
        StreamingOutput streamingOutput = out -> out.write(payload);

        var record = invokeAroundWriteTo(contractId, 200, traceContext, streamingOutput);

        assertThat(record.getContractId()).isEqualTo(contractId);
        assertThat(record.getResponseSize()).isEqualTo(payload.length);
        assertThat(record.getTraceContext()).isEqualTo(traceContext);
        assertThat(record.getParticipantId()).isEqualTo(PARTICIPANT_ID);
        assertThat(record.getResponseStatusCode()).isEqualTo(200);
    }

    @Test
    void aroundWriteTo_noPropertiesSet_skipsBillingWithoutThrowing() throws IOException {
        // filter() never set billing.* when it skipped a Contract-Id-less request (see
        // filter_missingContractId_skipsBillingWithoutThrowing) -- aroundWriteTo still runs for
        // any response with a body, so it must not unbox a null billing.status into an NPE here.
        WriterInterceptorContext writerContext = mock();
        when(writerContext.getProperty(CONTRACT_ID_PROPERTY)).thenReturn(null);
        when(writerContext.getEntity()).thenReturn((StreamingOutput) out -> out.write("unauthorized".getBytes()));
        when(writerContext.getOutputStream()).thenReturn(OutputStream.nullOutputStream());
        doAnswer(inv -> {
            ((StreamingOutput) writerContext.getEntity()).write(OutputStream.nullOutputStream());
            return null;
        }).when(writerContext).proceed();

        publisher.aroundWriteTo(writerContext);

        verify(telemetryRecordStore, never()).save(any());
    }

    @Test
    void aroundWriteTo_responseSizeMatchesArbitraryPayloadSize() throws IOException {
        var payloadSize = ThreadLocalRandom.current().nextInt(1, 10_000_000);
        StreamingOutput streamingOutput = out -> out.write(new byte[payloadSize]);

        var record = invokeAroundWriteTo("contract-123", 200, new HashMap<>(), streamingOutput);

        assertThat(record.getResponseSize()).isEqualTo(payloadSize);
    }

    /**
     * Directly drives aroundWriteTo(), independent of filter(): stubs the properties it reads
     * and simulates JAX-RS resolving the entity to {@code streamingOutput} then writing it
     * through the OutputStream the publisher installs.
     */
    private DataConsumptionRecord invokeAroundWriteTo(String contractId, int status, HashMap<String, String> traceContext, StreamingOutput streamingOutput) throws IOException {
        WriterInterceptorContext writerContext = mock();
        when(writerContext.getProperty(CONTRACT_ID_PROPERTY)).thenReturn(contractId);
        when(writerContext.getProperty(TRACE_CONTEXT_PROPERTY)).thenReturn(traceContext);
        when(writerContext.getProperty(STATUS_PROPERTY)).thenReturn(status);
        when(writerContext.getEntity()).thenReturn(streamingOutput);
        when(writerContext.getOutputStream()).thenReturn(OutputStream.nullOutputStream());

        var outputCaptor = ArgumentCaptor.forClass(OutputStream.class);
        doAnswer(inv -> null).when(writerContext).setOutputStream(outputCaptor.capture());
        doAnswer(inv -> {
            ((StreamingOutput) writerContext.getEntity()).write(outputCaptor.getValue());
            return null;
        }).when(writerContext).proceed();

        publisher.aroundWriteTo(writerContext);

        var recordCaptor = ArgumentCaptor.forClass(DataConsumptionRecord.class);
        verify(telemetryRecordStore, times(1)).save(recordCaptor.capture());
        return recordCaptor.getValue();
    }
}
