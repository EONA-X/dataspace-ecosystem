package org.eclipse.dse.edc.spi.telemetryagent;

/**
 * Request property names shared between the data plane controllers that resolve the billed
 * agreement and the publisher that bills it. Keeping a single definition here means a rename
 * breaks compilation instead of silently disabling billing.
 */
public final class BillingRequestProperties {

    /**
     * Agreement id derived server-side from the validated access token. It is the only source
     * the billing publisher reads: a client-supplied header is never trusted for billing.
     */
    public static final String RESOLVED_AGREEMENT_ID_PROPERTY = "billing.resolvedAgreementId";

    /**
     * Properties the billing publisher passes from its response filter to its writer interceptor.
     */
    public static final String CONTRACT_ID_PROPERTY = "billing.contractId";
    public static final String TRACE_CONTEXT_PROPERTY = "billing.traceContext";
    public static final String STATUS_PROPERTY = "billing.status";

    public static final String TRACE_PARENT_HEADER = "traceparent";

    private BillingRequestProperties() {
    }
}
