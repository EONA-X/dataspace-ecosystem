package org.eclipse.dse.iam.core;

import org.eclipse.dse.spi.telemetry.RequestTelemetryPolicyContext;
import org.eclipse.edc.policy.context.request.spi.RequestCatalogPolicyContext;
import org.eclipse.edc.policy.context.request.spi.RequestContractNegotiationPolicyContext;
import org.eclipse.edc.policy.context.request.spi.RequestTransferProcessPolicyContext;
import org.eclipse.edc.policy.engine.spi.PolicyEngine;
import org.eclipse.edc.runtime.metamodel.annotation.Inject;
import org.eclipse.edc.runtime.metamodel.annotation.Setting;
import org.eclipse.edc.spi.core.VcTypeScopeAlias;
import org.eclipse.edc.spi.system.ServiceExtension;
import org.eclipse.edc.spi.system.ServiceExtensionContext;

import static org.eclipse.edc.spi.core.CoreConstants.DSE_VC_TYPE_SCOPE_ALIAS_SETTING;
import static org.eclipse.edc.spi.core.CoreConstants.readAllCredentialsScopes;


public class IatpPatchExtension implements ServiceExtension {

    @Setting(description = "VC-type scope alias put in DCP presentation-query scopes. Legacy EONA-X alias (org.eclipse.dse.vc.type) when not set; " +
            "set to 'org.eclipse.dspace.dcp.vc.type' (DCP 1.0) only once every EONA-X identity hub accepts it.",
            key = DSE_VC_TYPE_SCOPE_ALIAS_SETTING, required = false)
    private String scopeAlias;

    @Inject
    private PolicyEngine policyEngine;

    @Override
    public void initialize(ServiceExtensionContext context) {
        var readAllCredentialScope = readAllCredentialsScopes(VcTypeScopeAlias.fromSetting(scopeAlias));
        policyEngine.registerPostValidator(RequestCatalogPolicyContext.class, new DefaultScopeExtractor<>(readAllCredentialScope));
        policyEngine.registerPostValidator(RequestContractNegotiationPolicyContext.class, new DefaultScopeExtractor<>(readAllCredentialScope));
        policyEngine.registerPostValidator(RequestTransferProcessPolicyContext.class, new DefaultScopeExtractor<>(readAllCredentialScope));
        policyEngine.registerPostValidator(RequestCatalogDiscoveryContext.class, new DefaultScopeExtractor<>(readAllCredentialScope));
        policyEngine.registerPostValidator(RequestTelemetryPolicyContext.class, new DefaultScopeExtractor<>(readAllCredentialScope));
    }
}

