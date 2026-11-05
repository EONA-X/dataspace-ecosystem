package org.eclipse.edc.dse.controlplane.catalog;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.eclipse.edc.dse.controlplane.catalog.filter.AuthorityCatalogDidResolver;
import org.eclipse.edc.dse.controlplane.catalog.filter.CatalogFilteringController;
import org.eclipse.edc.iam.did.spi.resolution.DidResolverRegistry;
import org.eclipse.edc.runtime.metamodel.annotation.Extension;
import org.eclipse.edc.runtime.metamodel.annotation.Inject;
import org.eclipse.edc.runtime.metamodel.annotation.Setting;
import org.eclipse.edc.spi.core.VcTypeScopeAlias;
import org.eclipse.edc.spi.iam.IdentityService;
import org.eclipse.edc.spi.system.ServiceExtension;
import org.eclipse.edc.spi.system.ServiceExtensionContext;
import org.eclipse.edc.web.spi.WebService;
import org.eclipse.edc.web.spi.configuration.ApiContext;

import java.time.Clock;

import static org.eclipse.edc.spi.core.CoreConstants.DSE_VC_TYPE_SCOPE_ALIAS_SETTING;

@Extension("Extension for participant catalog filtering")
public class FederatedCatalogFilteringExtension implements ServiceExtension {

    @Inject
    IdentityService identityService;

    @Inject
    private WebService webService;

    @Setting(description = "Authority did", key = "dse.authority.did", required = true)
    public String authorityDid;

    @Setting(description = "VC-type scope alias put in the scope of the token sent to the authority catalog filter. " +
            "Legacy EONA-X alias (org.eclipse.dse.vc.type) when not set; set to 'org.eclipse.dspace.dcp.vc.type' (DCP 1.0) only once every EONA-X identity hub accepts it.",
            key = DSE_VC_TYPE_SCOPE_ALIAS_SETTING, required = false)
    private String scopeAlias;

    @Inject
    private Clock clock;

    @Override
    public String name() {
        return "Participant Catalog Filtering Extension";
    }

    @Inject
    private DidResolverRegistry didResolverRegistry;

    @Override
    public void initialize(ServiceExtensionContext context) {
        var vcTypeScopeAlias = VcTypeScopeAlias.fromSetting(scopeAlias);
        var participantId = context.getSetting("edc.participant.id", ServiceExtensionContext.ANONYMOUS_PARTICIPANT);
        webService.registerResource(ApiContext.MANAGEMENT, new CatalogFilteringController(
                new AuthorityCatalogDidResolver(didResolverRegistry, authorityDid), context.getMonitor(), identityService, participantId, clock, authorityDid, didResolverRegistry, new ObjectMapper(), vcTypeScopeAlias));
    }

}