package org.eclipse.dse.iam.core;

import org.eclipse.dse.spi.telemetry.RequestTelemetryPolicyContext;
import org.eclipse.edc.policy.context.request.spi.RequestCatalogPolicyContext;
import org.eclipse.edc.policy.context.request.spi.RequestContractNegotiationPolicyContext;
import org.eclipse.edc.policy.context.request.spi.RequestTransferProcessPolicyContext;
import org.eclipse.edc.policy.engine.spi.PolicyEngine;
import org.eclipse.edc.runtime.metamodel.annotation.Inject;
import org.eclipse.edc.spi.system.ServiceExtension;
import org.eclipse.edc.spi.system.ServiceExtensionContext;

import java.util.Set;

import static org.eclipse.edc.spi.core.CoreConstants.DSE_READ_DOMAIN_CREDENTIAL_SCOPE;
import static org.eclipse.edc.spi.core.CoreConstants.DSE_READ_MEMBERSHIP_CREDENTIAL_SCOPE;


public class IatpPatchExtension implements ServiceExtension {

    private static final Set<String> READ_CREDENTIAL_SCOPES = Set.of(DSE_READ_MEMBERSHIP_CREDENTIAL_SCOPE, DSE_READ_DOMAIN_CREDENTIAL_SCOPE);

    @Inject
    private PolicyEngine policyEngine;

    @Override
    public void initialize(ServiceExtensionContext context) {
        policyEngine.registerPostValidator(RequestCatalogPolicyContext.class, new DefaultScopeExtractor<>(READ_CREDENTIAL_SCOPES));
        policyEngine.registerPostValidator(RequestContractNegotiationPolicyContext.class, new DefaultScopeExtractor<>(READ_CREDENTIAL_SCOPES));
        policyEngine.registerPostValidator(RequestTransferProcessPolicyContext.class, new DefaultScopeExtractor<>(READ_CREDENTIAL_SCOPES));
        policyEngine.registerPostValidator(RequestCatalogDiscoveryContext.class, new DefaultScopeExtractor<>(READ_CREDENTIAL_SCOPES));
        policyEngine.registerPostValidator(RequestTelemetryPolicyContext.class, new DefaultScopeExtractor<>(READ_CREDENTIAL_SCOPES));
    }
}

