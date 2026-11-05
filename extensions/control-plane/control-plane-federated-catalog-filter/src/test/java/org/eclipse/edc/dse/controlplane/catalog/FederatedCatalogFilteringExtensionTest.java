package org.eclipse.edc.dse.controlplane.catalog;

import org.eclipse.edc.boot.system.injection.ObjectFactory;
import org.eclipse.edc.dse.controlplane.catalog.filter.CatalogFilteringController;
import org.eclipse.edc.junit.extensions.DependencyInjectionExtension;
import org.eclipse.edc.spi.EdcException;
import org.eclipse.edc.spi.core.VcTypeScopeAlias;
import org.eclipse.edc.spi.system.ServiceExtensionContext;
import org.eclipse.edc.spi.system.configuration.Config;
import org.eclipse.edc.spi.system.configuration.ConfigFactory;
import org.eclipse.edc.web.spi.WebService;
import org.eclipse.edc.web.spi.configuration.ApiContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.eclipse.edc.spi.core.CoreConstants.DSE_VC_TYPE_SCOPE_ALIAS_SETTING;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(DependencyInjectionExtension.class)
class FederatedCatalogFilteringExtensionTest {

    private final WebService webService = mock();

    @BeforeEach
    void setUp(ServiceExtensionContext context) {
        context.registerService(WebService.class, webService);
    }

    @Test
    void initialize_dcpAlias_registersController(ServiceExtensionContext context, ObjectFactory objectFactory) {
        when(context.getConfig()).thenReturn(config(VcTypeScopeAlias.DCP.value()));
        var extension = objectFactory.constructInstance(FederatedCatalogFilteringExtension.class);

        extension.initialize(context);

        verify(webService).registerResource(eq(ApiContext.MANAGEMENT), any(CatalogFilteringController.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "org.eclipse.dspace.dcp.vc.typ", "org.example.unknown.vc.type"})
    void initialize_invalidAlias_failsBoot(String invalidAlias, ServiceExtensionContext context, ObjectFactory objectFactory) {
        when(context.getConfig()).thenReturn(config(invalidAlias));
        var extension = objectFactory.constructInstance(FederatedCatalogFilteringExtension.class);

        assertThatThrownBy(() -> extension.initialize(context))
                .isInstanceOf(EdcException.class)
                .hasMessageContaining(DSE_VC_TYPE_SCOPE_ALIAS_SETTING);
        verifyNoInteractions(webService);
    }

    private static Config config(String scopeAlias) {
        var settings = new HashMap<String, String>(Map.of("dse.authority.did", "did:web:authority"));
        settings.put(DSE_VC_TYPE_SCOPE_ALIAS_SETTING, scopeAlias);
        return ConfigFactory.fromMap(settings);
    }
}
