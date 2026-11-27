package org.eclipse.dse.common.discovery;

import org.eclipse.edc.protocol.spi.discovery.DiscoveryRequest;
import org.eclipse.edc.protocol.spi.discovery.DiscoveryResponse;
import org.eclipse.edc.protocol.spi.discovery.DiscoveryService;
import org.eclipse.edc.protocol.spi.discovery.DiscoveryUrlResolver;
import org.eclipse.edc.spi.result.ServiceResult;

import java.util.List;

class NoopDiscoveryService implements DiscoveryService {

    static final String UNSUPPORTED = "Counter-party discovery is not available in this runtime";

    @Override
    public ServiceResult<List<DiscoveryResponse>> discover(String participantContextId, DiscoveryRequest request) {
        return ServiceResult.unexpected(UNSUPPORTED);
    }

    @Override
    public void registerResolver(DiscoveryUrlResolver resolver) {
        // nothing is ever resolved here, so there is nothing to keep
    }
}
