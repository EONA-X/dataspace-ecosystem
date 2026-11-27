package org.eclipse.edc.connector.controlplane.transfer.dataplane.flow;

import org.eclipse.edc.connector.controlplane.asset.spi.index.AssetIndex;
import org.eclipse.edc.connector.controlplane.transfer.spi.types.TransferProcess;
import org.eclipse.edc.policy.model.Policy;
import org.eclipse.edc.spi.types.domain.DataAddress;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class KafkaFlowControllerTest {

    private final KafkaFlowController controller = new KafkaFlowController(mock(AssetIndex.class));

    @Test
    void start_returnsTheContentAddressAsReference_withTheTransferAndContractIds() {
        var content = DataAddress.Builder.newInstance()
                .type("Kafka")
                .property("topic", "orders")
                .property("kafka.bootstrap.servers", "proxy-provider:30001")
                .build();
        var transfer = TransferProcess.Builder.newInstance()
                .id("transfer-1")
                .correlationId("correlation-1")
                .contractId("contract-1")
                .transferType(KafkaFlowController.KAFKA_BROKER_PULL)
                .contentDataAddress(content)
                .build();

        var result = controller.start(transfer, Policy.Builder.newInstance().build());

        assertThat(result.succeeded()).isTrue();
        var edr = result.getContent().getDataAddress();
        // The content address properties include its type, so the reference keeps "Kafka": the proxy discovery relies on it.
        assertThat(edr.getType()).isEqualTo("Kafka");
        assertThat(edr.getStringProperty("topic")).isEqualTo("orders");
        assertThat(edr.getStringProperty("kafka.bootstrap.servers")).isEqualTo("proxy-provider:30001");
        // Literals on purpose: the keys EndpointDataReference carried until EDC 0.16, which consumers read.
        assertThat(edr.getStringProperty("https://w3id.org/edc/v0.0.1/ns/id")).isEqualTo("correlation-1");
        assertThat(edr.getStringProperty("https://w3id.org/edc/v0.0.1/ns/contractId")).isEqualTo("contract-1");
    }

    @Test
    void suspend_isRefused_becauseThereIsNoDataPlaneToSuspend() {
        var transfer = TransferProcess.Builder.newInstance().id("transfer-1").transferType(KafkaFlowController.KAFKA_BROKER_PULL).build();

        assertThat(controller.suspend(transfer).failed()).isTrue();
    }

    @Test
    void startedAndCompleted_succeedWithoutAnyDataPlaneCall() {
        var transfer = TransferProcess.Builder.newInstance().id("transfer-1").transferType(KafkaFlowController.KAFKA_BROKER_PULL).build();

        assertThat(controller.started(transfer).succeeded()).isTrue();
        assertThat(controller.completed(transfer).succeeded()).isTrue();
    }
}
