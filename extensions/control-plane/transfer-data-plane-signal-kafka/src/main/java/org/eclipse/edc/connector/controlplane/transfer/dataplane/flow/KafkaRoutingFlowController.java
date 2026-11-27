package org.eclipse.edc.connector.controlplane.transfer.dataplane.flow;

import org.eclipse.edc.connector.controlplane.asset.spi.domain.Asset;
import org.eclipse.edc.connector.controlplane.transfer.spi.flow.DataFlowController;
import org.eclipse.edc.connector.controlplane.transfer.spi.types.DataFlowResponse;
import org.eclipse.edc.connector.controlplane.transfer.spi.types.TransferProcess;
import org.eclipse.edc.policy.model.Policy;
import org.eclipse.edc.spi.response.StatusResult;

import java.util.HashSet;
import java.util.Set;

/**
 * Routes Kafka broker transfers to the {@link KafkaFlowController} and every other transfer to the
 * controller the runtime already provides.
 * <p>
 * EDC 0.16 removed {@code DataFlowManager}: the runtime has a single {@link DataFlowController}, so the
 * per-transfer selection by priority has to be done here.
 */
public class KafkaRoutingFlowController implements DataFlowController {

    private final DataFlowController kafka;
    private final DataFlowController delegate;

    public KafkaRoutingFlowController(DataFlowController kafka, DataFlowController delegate) {
        this.kafka = kafka;
        this.delegate = delegate;
    }

    @Override
    public boolean canHandle(TransferProcess transferProcess) {
        return kafka.canHandle(transferProcess) || delegate.canHandle(transferProcess);
    }

    @Override
    public StatusResult<DataFlowResponse> prepare(TransferProcess transferProcess, Policy policy) {
        return select(transferProcess).prepare(transferProcess, policy);
    }

    @Override
    public StatusResult<DataFlowResponse> start(TransferProcess transferProcess, Policy policy) {
        return select(transferProcess).start(transferProcess, policy);
    }

    @Override
    public StatusResult<Void> suspend(TransferProcess transferProcess) {
        return select(transferProcess).suspend(transferProcess);
    }

    @Override
    public StatusResult<DataFlowResponse> resume(TransferProcess transferProcess) {
        return select(transferProcess).resume(transferProcess);
    }

    @Override
    public StatusResult<Void> terminate(TransferProcess transferProcess) {
        return select(transferProcess).terminate(transferProcess);
    }

    @Override
    public StatusResult<Void> started(TransferProcess transferProcess) {
        return select(transferProcess).started(transferProcess);
    }

    @Override
    public StatusResult<Void> completed(TransferProcess transferProcess) {
        return select(transferProcess).completed(transferProcess);
    }

    @Override
    public Set<String> transferTypesFor(Asset asset) {
        Set<String> types = new HashSet<>(delegate.transferTypesFor(asset));
        types.addAll(kafka.transferTypesFor(asset));
        return types;
    }

    @Override
    public Set<String> transferTypesFor(String assetId) {
        Set<String> types = new HashSet<>(delegate.transferTypesFor(assetId));
        types.addAll(kafka.transferTypesFor(assetId));
        return types;
    }

    private DataFlowController select(TransferProcess transferProcess) {
        return kafka.canHandle(transferProcess) ? kafka : delegate;
    }
}
