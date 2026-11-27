package org.eclipse.dse.common.discovery;

import org.eclipse.edc.protocol.spi.discovery.DiscoveryRequest;
import org.eclipse.edc.protocol.spi.discovery.DiscoveryUrlResolver;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;

class NoopDiscoveryServiceExtensionTest {

    private final NoopDiscoveryServiceExtension extension = new NoopDiscoveryServiceExtension();

    @Test
    void providesDiscoveryService() {
        assertThat(extension.discoveryService()).isNotNull();
    }

    @Test
    void discover_failsInsteadOfReturningNoMatch() {
        var result = extension.discoveryService().discover("participant", new DiscoveryRequest("did:web:counter-party", "http://counter-party/dsp"));

        assertThat(result.failed()).isTrue();
        assertThat(result.getFailureDetail()).isEqualTo(NoopDiscoveryService.UNSUPPORTED);
    }

    @Test
    void registerResolver_acceptsTheResolverTheDcpCoreRegisters() {
        assertThatCode(() -> extension.discoveryService().registerResolver(mock(DiscoveryUrlResolver.class)))
                .doesNotThrowAnyException();
    }
}
