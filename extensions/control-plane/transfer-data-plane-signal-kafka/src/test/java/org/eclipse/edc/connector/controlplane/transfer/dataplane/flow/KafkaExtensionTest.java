package org.eclipse.edc.connector.controlplane.transfer.dataplane.flow;

import org.eclipse.edc.boot.system.DefaultServiceExtensionContext;
import org.eclipse.edc.boot.system.DependencyGraph;
import org.eclipse.edc.connector.controlplane.asset.spi.index.AssetIndex;
import org.eclipse.edc.connector.controlplane.transfer.spi.flow.DataFlowController;
import org.eclipse.edc.connector.controlplane.transfer.spi.types.DataFlowResponse;
import org.eclipse.edc.connector.controlplane.transfer.spi.types.TransferProcess;
import org.eclipse.edc.junit.extensions.DependencyInjectionExtension;
import org.eclipse.edc.policy.model.Policy;
import org.eclipse.edc.runtime.metamodel.annotation.Provider;
import org.eclipse.edc.spi.monitor.Monitor;
import org.eclipse.edc.spi.response.StatusResult;
import org.eclipse.edc.spi.system.ServiceExtension;
import org.eclipse.edc.spi.system.ServiceExtensionContext;
import org.eclipse.edc.spi.system.configuration.ConfigFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(DependencyInjectionExtension.class)
class KafkaExtensionTest {

    private final DataFlowController runtimeController = mock();

    @BeforeEach
    void setUp(ServiceExtensionContext context) {
        context.registerService(DataFlowController.class, runtimeController);
    }

    @Test
    void providedController_sendsTheTransfersKafkaDoesNotHandleToTheInjectedRuntimeController(KafkaExtension extension) {
        var expected = StatusResult.success(DataFlowResponse.Builder.newInstance().build());
        when(runtimeController.start(any(), any())).thenReturn(expected);

        var result = extension.dataFlowController().start(transfer("HttpData-PULL"), Policy.Builder.newInstance().build());

        assertThat(result).isSameAs(expected);
    }

    @Test
    void providedController_keepsKafkaBrokerPullAwayFromTheRuntimeController(KafkaExtension extension) {
        var result = extension.dataFlowController().start(transfer(KafkaFlowController.KAFKA_BROKER_PULL), Policy.Builder.newInstance().build());

        assertThat(result.succeeded()).isTrue();
        verifyNoInteractions(runtimeController);
    }

    /**
     * The extension injects and provides the same type: EDC must not see that as a cycle, and must load it after the
     * extension that provides the original controller (EDC then logs "service replaced", which is expected).
     * The providers are not default ones, like the real runtime controller provider.
     */
    @Test
    void injectingAndProvidingTheSameType_hasNoDependencyCycle_andLoadsAfterTheOriginalProvider() {
        var context = new DefaultServiceExtensionContext(mock(Monitor.class), ConfigFactory.empty());
        var kafka = new KafkaExtension();
        var runtime = new RuntimeControllerExtension();
        List<ServiceExtension> extensions = List.of(new AssetIndexExtension(), kafka, runtime);

        var graph = DependencyGraph.of(context, extensions);

        assertThat(graph.isValid()).isTrue();
        assertThat(graph.getExtensions()).containsExactlyInAnyOrder(extensions.toArray(new ServiceExtension[0]));
        assertThat(graph.getExtensions().indexOf(runtime)).isLessThan(graph.getExtensions().indexOf(kafka));
    }

    private TransferProcess transfer(String transferType) {
        return TransferProcess.Builder.newInstance()
                .id("transfer-" + transferType)
                .transferType(transferType)
                .contentDataAddress(org.eclipse.edc.spi.types.domain.DataAddress.Builder.newInstance().type("Kafka").build())
                .build();
    }

    static class RuntimeControllerExtension implements ServiceExtension {

        @Provider
        public DataFlowController runtimeController() {
            return mock(DataFlowController.class);
        }
    }

    /**
     * Provides the other dependency of {@link KafkaExtension} from a separate extension, so that the only thing
     * ordering Kafka after the runtime extension is the controller it replaces.
     */
    static class AssetIndexExtension implements ServiceExtension {

        @Provider
        public AssetIndex assetIndex() {
            return mock(AssetIndex.class);
        }
    }
}
