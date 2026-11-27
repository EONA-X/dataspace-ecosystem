package org.eclipse.edc.connector.controlplane.transfer.dataplane.flow;

import org.eclipse.edc.connector.controlplane.asset.spi.domain.Asset;
import org.eclipse.edc.connector.controlplane.asset.spi.index.AssetIndex;
import org.eclipse.edc.connector.controlplane.transfer.spi.flow.DataFlowController;
import org.eclipse.edc.connector.controlplane.transfer.spi.types.DataFlowResponse;
import org.eclipse.edc.connector.controlplane.transfer.spi.types.TransferProcess;
import org.eclipse.edc.policy.model.Policy;
import org.eclipse.edc.spi.response.StatusResult;
import org.eclipse.edc.spi.types.domain.DataAddress;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class KafkaRoutingFlowControllerTest {

    private final DataFlowController delegate = mock();
    private final AssetIndex assetIndex = mock();
    private final KafkaRoutingFlowController router = new KafkaRoutingFlowController(new KafkaFlowController(assetIndex), delegate);

    @Test
    void start_kafkaBrokerPull_isHandledByTheKafkaControllerOnly() {
        var transfer = transfer(KafkaFlowController.KAFKA_BROKER_PULL);

        var result = router.start(transfer, Policy.Builder.newInstance().build());

        assertThat(result.succeeded()).isTrue();
        verifyNoInteractions(delegate);
    }

    @Test
    void prepare_kafkaBrokerPull_succeedsWithoutProvisioning() {
        var result = router.prepare(transfer(KafkaFlowController.KAFKA_BROKER_PULL), Policy.Builder.newInstance().build());

        assertThat(result.succeeded()).isTrue();
        assertThat(result.getContent().isAsync()).isFalse();
        verifyNoInteractions(delegate);
    }

    @Test
    void start_otherTransferType_isHandledByTheRuntimeController() {
        var transfer = transfer("HttpData-PULL");
        var expected = StatusResult.success(DataFlowResponse.Builder.newInstance().build());
        when(delegate.start(any(), any())).thenReturn(expected);

        var result = router.start(transfer, Policy.Builder.newInstance().build());

        assertThat(result).isSameAs(expected);
    }

    @Test
    void terminate_kafkaBrokerPull_isRefusedByTheKafkaControllerWithoutCallingTheRuntimeController() {
        var result = router.terminate(transfer(KafkaFlowController.KAFKA_BROKER_PULL));

        assertThat(result.failed()).isTrue();
        verify(delegate, never()).terminate(any());
    }

    @Test
    void resume_kafkaBrokerPull_isRefusedByTheKafkaControllerWithoutCallingTheRuntimeController() {
        var result = router.resume(transfer(KafkaFlowController.KAFKA_BROKER_PULL));

        assertThat(result.failed()).isTrue();
        verify(delegate, never()).resume(any());
    }

    @Test
    void lifecycleCallbacks_otherTransferType_goToTheRuntimeController() {
        var transfer = transfer("HttpData-PUSH");
        when(delegate.started(transfer)).thenReturn(StatusResult.success());
        when(delegate.completed(transfer)).thenReturn(StatusResult.success());
        when(delegate.suspend(transfer)).thenReturn(StatusResult.success());
        when(delegate.resume(transfer)).thenReturn(StatusResult.success(DataFlowResponse.Builder.newInstance().build()));
        when(delegate.terminate(transfer)).thenReturn(StatusResult.success());

        router.started(transfer);
        router.completed(transfer);
        router.suspend(transfer);
        router.resume(transfer);
        router.terminate(transfer);

        verify(delegate).started(transfer);
        verify(delegate).completed(transfer);
        verify(delegate).suspend(transfer);
        verify(delegate).resume(transfer);
        verify(delegate).terminate(transfer);
    }

    @Test
    void lifecycleCallbacks_kafkaBrokerPull_neverReachTheRuntimeController() {
        var transfer = transfer(KafkaFlowController.KAFKA_BROKER_PULL);

        assertThat(router.started(transfer).succeeded()).isTrue();
        assertThat(router.completed(transfer).succeeded()).isTrue();
        assertThat(router.suspend(transfer).failed()).isTrue();

        verifyNoInteractions(delegate);
    }

    @Test
    void canHandle_isTrueForKafkaBrokerPull_andFollowsTheRuntimeControllerForTheRest() {
        var http = transfer("HttpData-PULL");
        var unknown = transfer("Unknown-PULL");
        when(delegate.canHandle(http)).thenReturn(true);
        when(delegate.canHandle(unknown)).thenReturn(false);

        assertThat(router.canHandle(transfer(KafkaFlowController.KAFKA_BROKER_PULL))).isTrue();
        assertThat(router.canHandle(http)).isTrue();
        assertThat(router.canHandle(unknown)).isFalse();
    }

    @Test
    void transferTypes_comeFromTheRuntimeController() {
        var asset = Asset.Builder.newInstance().id("asset-1").build();
        when(delegate.transferTypesFor(asset)).thenReturn(Set.of("HttpData-PULL", "Sftp-PULL"));
        when(delegate.transferTypesFor("asset-1")).thenReturn(Set.of("HttpData-PULL"));

        assertThat(router.transferTypesFor(asset)).containsExactlyInAnyOrder("HttpData-PULL", "Sftp-PULL");
        assertThat(router.transferTypesFor("asset-1")).containsExactly("HttpData-PULL");
    }

    @Test
    void transferTypes_kafkaAsset_addsKafkaBrokerPull() {
        var asset = asset("kafka-1", "Kafka");
        when(delegate.transferTypesFor(asset)).thenReturn(Set.of());
        when(delegate.transferTypesFor("kafka-1")).thenReturn(Set.of());
        when(assetIndex.findById("kafka-1")).thenReturn(asset);

        assertThat(router.transferTypesFor(asset)).containsExactly(KafkaFlowController.KAFKA_BROKER_PULL);
        assertThat(router.transferTypesFor("kafka-1")).containsExactly(KafkaFlowController.KAFKA_BROKER_PULL);
    }

    @Test
    void transferTypes_kafkaAssetTypeInOtherCase_addsKafkaBrokerPull() {
        var asset = asset("kafka-lower", "kafka");
        when(delegate.transferTypesFor(asset)).thenReturn(Set.of());
        when(delegate.transferTypesFor("kafka-lower")).thenReturn(Set.of());
        when(assetIndex.findById("kafka-lower")).thenReturn(asset);

        assertThat(router.transferTypesFor(asset)).containsExactly(KafkaFlowController.KAFKA_BROKER_PULL);
        assertThat(router.transferTypesFor("kafka-lower")).containsExactly(KafkaFlowController.KAFKA_BROKER_PULL);
    }

    @Test
    void transferTypes_nonKafkaAsset_addsNothing() {
        var asset = asset("http-1", "HttpData");
        when(delegate.transferTypesFor(asset)).thenReturn(Set.of("HttpData-PULL"));
        when(delegate.transferTypesFor("http-1")).thenReturn(Set.of("HttpData-PULL"));
        when(assetIndex.findById("http-1")).thenReturn(asset);

        assertThat(router.transferTypesFor(asset)).containsExactly("HttpData-PULL");
        assertThat(router.transferTypesFor("http-1")).containsExactly("HttpData-PULL");
    }

    @Test
    void transferTypes_unknownAssetId_addsNothing() {
        when(delegate.transferTypesFor("missing")).thenReturn(Set.of());
        when(assetIndex.findById("missing")).thenReturn(null);

        assertThat(router.transferTypesFor("missing")).isEmpty();
    }

    private Asset asset(String id, String dataAddressType) {
        return Asset.Builder.newInstance()
                .id(id)
                .dataAddress(DataAddress.Builder.newInstance().type(dataAddressType).build())
                .build();
    }

    private TransferProcess transfer(String transferType) {
        return TransferProcess.Builder.newInstance()
                .id("transfer-" + transferType)
                .transferType(transferType)
                .contentDataAddress(org.eclipse.edc.spi.types.domain.DataAddress.Builder.newInstance().type("Kafka").build())
                .build();
    }
}
