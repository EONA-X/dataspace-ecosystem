package org.eclipse.edc.connector.controlplane.transfer.dataplane.flow;

import org.eclipse.edc.connector.controlplane.asset.spi.domain.Asset;
import org.eclipse.edc.connector.controlplane.asset.spi.index.AssetIndex;
import org.eclipse.edc.connector.controlplane.transfer.spi.flow.DataFlowController;
import org.eclipse.edc.connector.controlplane.transfer.spi.types.DataFlowResponse;
import org.eclipse.edc.connector.controlplane.transfer.spi.types.TransferProcess;
import org.eclipse.edc.policy.model.Policy;
import org.eclipse.edc.spi.response.StatusResult;
import org.eclipse.edc.spi.types.domain.DataAddress;

import java.util.Collections;
import java.util.Optional;
import java.util.Set;

import static org.eclipse.edc.spi.constants.CoreConstants.EDC_NAMESPACE;
import static org.eclipse.edc.spi.response.ResponseStatus.FATAL_ERROR;

/**
 * Handles Kafka-based asset transfers by managing the flow of data directly between the consumer and the Kafka broker.
 * <p>
 * This controller does not involve a dedicated data plane; instead, data is accessed directly from the Kafka broker or proxy.
 * As a result, operations such as suspend, terminate, and provision are not supported.
 * It declares {@link #KAFKA_BROKER_PULL} for Kafka assets itself, since no data plane lists Kafka as a source type.
 * This class is intended for scenarios where Kafka assets are transferred without intermediary data plane components.
 */

public class KafkaFlowController implements DataFlowController {

    public static final String KAFKA_BROKER_PULL = "KafkaBroker-PULL";
    public static final String KAFKA_ASSET_TYPE = "Kafka";

    private final AssetIndex assetIndex;

    public KafkaFlowController(AssetIndex assetIndex) {
        this.assetIndex = assetIndex;
    }

    // EDC 0.17 removed EndpointDataReference: same keys as before, kept as plain DataAddress properties.
    static final String EDR_SIMPLE_TYPE = "EDR";
    static final String EDR_ID = EDC_NAMESPACE + "id";
    static final String EDR_CONTRACT_ID = EDC_NAMESPACE + "contractId";

    @Override
    public boolean canHandle(TransferProcess transferProcess) {
        return KAFKA_BROKER_PULL.equals(transferProcess.getTransferType());
    }

    /**
     * Kafka-based assets do not support "suspend" operation because there is no dedicated data plane deployed
     * to suspend the Kafka transfer. The data is transferred directly from the Kafka broker/proxy without passing through the data plane.
     *
     * @param transferProcess object containing transfer process state
     * @return void
     */
    @Override
    public StatusResult<Void> suspend(TransferProcess transferProcess) {
        return StatusResult.failure(FATAL_ERROR, "Suspend operation is not supported for Kafka based assets as they transfer directly from the broker without a dedicated data plane");
    }

    /**
     * Suspend is refused for Kafka assets, so there is never a suspended flow to resume.
     *
     * @param transferProcess object containing transfer process state
     * @return a fatal failure
     */
    @Override
    public StatusResult<DataFlowResponse> resume(TransferProcess transferProcess) {
        return StatusResult.failure(FATAL_ERROR, "Resume operation is not supported for Kafka based assets as they transfer directly from the broker without a dedicated data plane");
    }

    /**
     * Kafka-based assets do not support "terminate" operation because there is no dedicated data plane deployed
     * to terminate the Kafka transfer. The data is transferred directly from the Kafka broker/proxy without passing through the data plane
     *
     * @param transferProcess object containing transfer process state
     * @return void
     */
    @Override
    public StatusResult<Void> terminate(TransferProcess transferProcess) {
        return StatusResult.failure(FATAL_ERROR, "Terminate operation is not supported for Kafka based assets as they transfer directly from the broker without a dedicated data plane");
    }

    /**
     * Since EDC 0.16 the provider rejects a transfer type missing from this set (0.14 did not check it). There is no
     * data plane for Kafka assets, so the runtime controller returns nothing for them.
     *
     * @param asset asset added by provider
     * @return {@link #KAFKA_BROKER_PULL} for a Kafka asset (type matched ignoring case, like the Kafka proxy discovery),
     *         otherwise an empty set
     */
    @Override
    public Set<String> transferTypesFor(Asset asset) {
        var dataAddress = asset.getDataAddress();
        if (dataAddress != null && KAFKA_ASSET_TYPE.equalsIgnoreCase(dataAddress.getType())) {
            return Set.of(KAFKA_BROKER_PULL);
        }
        return Collections.emptySet();
    }

    @Override
    public StatusResult<DataFlowResponse> start(TransferProcess transferProcess, Policy policy) {
        var contentDataAddress = transferProcess.getContentDataAddress();
        var kafkaDataAddress = DataAddress.Builder.newInstance()
                .type(EDR_SIMPLE_TYPE)
                .properties(contentDataAddress.getProperties())
                .property(EDR_ID, transferProcess.getCorrelationId())
                .property(EDR_CONTRACT_ID, transferProcess.getContractId())
                .build();
        return StatusResult.success(DataFlowResponse.Builder.newInstance().dataAddress(kafkaDataAddress).build());
    }

    /**
     * Nothing to prepare: the consumer reads straight from the Kafka broker/proxy. Since EDC 0.16 a failed
     * preparation terminates the transfer, so this must succeed, without provisioning.
     * It could later provision the provider proxy address in the content data address.
     *
     * @param transferProcess object containing transfer process state
     * @param policy policy that will be applied on the transfer
     * @return an empty, non-asynchronous response
     */
    @Override
    public StatusResult<DataFlowResponse> prepare(TransferProcess transferProcess, Policy policy) {
        return StatusResult.success(DataFlowResponse.Builder.newInstance().build());
    }

    @Override
    public StatusResult<Void> started(TransferProcess transferProcess) {
        return StatusResult.success();
    }

    @Override
    public StatusResult<Void> completed(TransferProcess transferProcess) {
        return StatusResult.success();
    }

    @Override
    public Set<String> transferTypesFor(String assetId) {
        return Optional.ofNullable(assetIndex.findById(assetId))
                .map(this::transferTypesFor)
                .orElseGet(Collections::emptySet);
    }
}
