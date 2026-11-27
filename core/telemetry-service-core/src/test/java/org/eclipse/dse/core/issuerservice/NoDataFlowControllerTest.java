package org.eclipse.dse.core.issuerservice;

import org.eclipse.edc.connector.controlplane.transfer.spi.types.TransferProcess;
import org.eclipse.edc.policy.model.Policy;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class NoDataFlowControllerTest {

    private final NoDataFlowController controller = new NoDataFlowController();
    private final TransferProcess transfer = TransferProcess.Builder.newInstance().id("transfer-1").build();

    @Test
    void handlesNoTransfer() {
        assertThat(controller.canHandle(transfer)).isFalse();
        assertThat(controller.transferTypesFor("asset-1")).isEmpty();
    }

    @Test
    void refusesEveryOperation() {
        var policy = Policy.Builder.newInstance().build();

        assertThat(controller.start(transfer, policy).failed()).isTrue();
        assertThat(controller.prepare(transfer, policy).failed()).isTrue();
        assertThat(controller.suspend(transfer).failed()).isTrue();
        assertThat(controller.resume(transfer).failed()).isTrue();
        assertThat(controller.terminate(transfer).failed()).isTrue();
        assertThat(controller.started(transfer).failed()).isTrue();
        assertThat(controller.completed(transfer).failed()).isTrue();
    }

    @Test
    void theDefaultExtensionProvidesIt() {
        assertThat(new TelemetryServiceDefaultExtension().dataFlowController()).isInstanceOf(NoDataFlowController.class);
    }
}
