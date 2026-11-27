package org.eclipse.dse.common.participantcontext;

import org.eclipse.edc.boot.BootServicesExtension;
import org.eclipse.edc.boot.system.DefaultServiceExtensionContext;
import org.eclipse.edc.boot.system.DependencyGraph;
import org.eclipse.edc.runtime.core.RuntimeCoreServicesExtension;
import org.eclipse.edc.spi.monitor.Monitor;
import org.eclipse.edc.spi.system.ServiceExtension;
import org.eclipse.edc.spi.system.configuration.ConfigFactory;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;

/**
 * Compiling against a new EDC version does not show injection cycles: they only appear when the runtime builds
 * its extension graph at boot, which took every launcher down on EDC 0.16 (BootServicesExtension started to
 * need the SingleParticipantContextSupplier this extension provides).
 */
class SingleParticipantContextVaultSeedDependencyGraphTest {

    @Test
    void withTheEdcCoreExtensions_hasNoDependencyCycle() {
        var context = new DefaultServiceExtensionContext(mock(Monitor.class), ConfigFactory.empty());
        List<ServiceExtension> extensions = List.of(
                new BootServicesExtension(),
                new RuntimeCoreServicesExtension(),
                new SingleParticipantContextVaultSeedExtension());

        assertThatCode(() -> DependencyGraph.of(context, extensions)).doesNotThrowAnyException();
    }
}
