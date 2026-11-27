package org.eclipse.dse.common.discovery;

import org.eclipse.edc.protocol.spi.discovery.DiscoveryService;
import org.eclipse.edc.runtime.metamodel.annotation.Extension;
import org.eclipse.edc.runtime.metamodel.annotation.Provider;
import org.eclipse.edc.spi.system.ServiceExtension;

/**
 * Provides the {@link DiscoveryService} that the DCP core requires since EDC 0.18, for the runtime that loads the
 * DCP core without the control plane core (the telemetry agent). It never discovers a counter-party: only the
 * control plane does, and it brings its own implementation, so this one is a default that yields to it. The other
 * runtimes already get a {@link DiscoveryService} from their BOM (identity hub, issuer service, telemetry service).
 */
@Extension(value = NoopDiscoveryServiceExtension.EXTENSION_NAME)
public class NoopDiscoveryServiceExtension implements ServiceExtension {

    public static final String EXTENSION_NAME = "Noop Discovery Service";

    @Override
    public String name() {
        return EXTENSION_NAME;
    }

    @Provider(isDefault = true)
    public DiscoveryService discoveryService() {
        return new NoopDiscoveryService();
    }
}
