package org.eclipse.edc.dse.dataplane.billing;

import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.container.ContainerResponseFilter;
import jakarta.ws.rs.ext.WriterInterceptor;
import jakarta.ws.rs.ext.WriterInterceptorContext;
import org.eclipse.dse.edc.spi.telemetryagent.BillingRequestProperties;
import org.eclipse.dse.edc.spi.telemetryagent.DataConsumptionRecord;
import org.eclipse.dse.edc.spi.telemetryagent.TelemetryRecordStore;
import org.eclipse.edc.spi.monitor.Monitor;
import org.eclipse.edc.spi.telemetry.Telemetry;

import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Map;
import java.util.Optional;

import static org.eclipse.dse.edc.spi.telemetryagent.BillingRequestProperties.CONTRACT_ID_PROPERTY;
import static org.eclipse.dse.edc.spi.telemetryagent.BillingRequestProperties.STATUS_PROPERTY;
import static org.eclipse.dse.edc.spi.telemetryagent.BillingRequestProperties.TRACE_CONTEXT_PROPERTY;
import static org.eclipse.dse.edc.spi.telemetryagent.BillingRequestProperties.TRACE_PARENT_HEADER;

public class DataConsumptionMetricsPublisher implements ContainerResponseFilter, WriterInterceptor {

    private final TelemetryRecordStore telemetryRecordStore;
    private final Monitor monitor;
    private final Telemetry telemetry;
    private final String ownDid;

    DataConsumptionMetricsPublisher(TelemetryRecordStore telemetryRecordStore, Monitor monitor, Telemetry telemetry, String ownDid) {
        this.telemetryRecordStore = telemetryRecordStore;
        this.monitor = monitor;
        this.telemetry = telemetry;
        this.ownDid = ownDid;
    }

    @Override
    public void filter(ContainerRequestContext requestContext, ContainerResponseContext responseContext) {
        // The agreement id is only ever the one the controller derived from the validated token.
        // The client-supplied Contract-Id header is deliberately not read: the client chooses it.
        var contractIdOpt = Optional.of(BillingRequestProperties.RESOLVED_AGREEMENT_ID_PROPERTY)
                .map(requestContext::getProperty)
                .filter(String.class::isInstance)
                .map(String.class::cast);
        if (contractIdOpt.isEmpty()) {
            // Don't throw: this filter runs on every response, including errors, and throwing
            // would clobber the response the request's own handler already built.
            skipBilling(responseContext.getStatus());
            return;
        }
        var contractId = contractIdOpt.get();
        var traceContext = telemetry.getCurrentTraceContext();
        var status = responseContext.getStatus();

        if (responseContext.getEntity() == null) {
            publish(contractId, 0L, status, traceContext);
            return;
        }

        // real body size is only known once JAX-RS actually serializes it -- see aroundWriteTo
        requestContext.setProperty(CONTRACT_ID_PROPERTY, contractId);
        requestContext.setProperty(TRACE_CONTEXT_PROPERTY, traceContext);
        requestContext.setProperty(STATUS_PROPERTY, status);
    }

    @Override
    public void aroundWriteTo(WriterInterceptorContext context) throws IOException, WebApplicationException {
        var countingOutput = new CountingOutputStream(context.getOutputStream());
        context.setOutputStream(countingOutput);
        try {
            context.proceed();
        } finally {
            var contractId = (String) context.getProperty(CONTRACT_ID_PROPERTY);
            // filter() only sets these properties once it has resolved an agreement id (see its own
            // early return) -- a null here means it never did, so there's nothing to bill.
            if (contractId != null) {
                @SuppressWarnings("unchecked")
                var traceContext = (Map<String, String>) context.getProperty(TRACE_CONTEXT_PROPERTY);
                var status = (int) context.getProperty(STATUS_PROPERTY);
                publish(contractId, countingOutput.getCount(), status, traceContext);
            }
        }
    }

    private void skipBilling(int status) {
        var message = "[BillingConsumptionMetrics] no resolved agreement id on this response (status=%d) -- skipping billing".formatted(status);
        if (status >= 200 && status < 300) {
            // A successful response served without a billable agreement is a fail-open (see #1048).
            monitor.warning(message);
        } else {
            monitor.debug(message);
        }
    }

    private void publish(String contractId, long responseSize, int status, Map<String, String> traceContext) {
        logPublication(contractId, responseSize, status, traceContext.get(TRACE_PARENT_HEADER));

        var record = DataConsumptionRecord.Builder.newInstance()
                .contractId(contractId)
                .responseSize(responseSize)
                .responseStatusCode(status)
                .participantId(ownDid)
                .traceContext(traceContext)
                .timestamp(System.currentTimeMillis())
                .build();

        telemetryRecordStore.save(record).onFailure(failure -> monitor.warning("Data consumption record %s was not stored: %s"
                .formatted(record.getId(), failure.getFailureDetail())));
    }

    private void logPublication(String contractId, long responseSize, int status, String traceParent) {
        monitor.debug("[BillingConsumptionMetrics] contractId=%s status=%d responseSize=%d bytes traceparent=%s"
                .formatted(contractId, status, responseSize, traceParent));
    }

    private static final class CountingOutputStream extends FilterOutputStream {

        private long count;

        CountingOutputStream(OutputStream out) {
            super(out);
        }

        @Override
        public void write(int b) throws IOException {
            out.write(b);
            count++;
        }

        @Override
        public void write(byte[] b, int off, int len) throws IOException {
            out.write(b, off, len);
            count += len;
        }

        long getCount() {
            return count;
        }
    }

}
