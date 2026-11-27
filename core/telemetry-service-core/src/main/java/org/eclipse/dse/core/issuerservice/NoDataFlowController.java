package org.eclipse.dse.core.issuerservice;

import org.eclipse.edc.connector.controlplane.asset.spi.domain.Asset;
import org.eclipse.edc.connector.controlplane.transfer.spi.flow.DataFlowController;
import org.eclipse.edc.connector.controlplane.transfer.spi.types.DataFlowResponse;
import org.eclipse.edc.connector.controlplane.transfer.spi.types.TransferProcess;
import org.eclipse.edc.policy.model.Policy;
import org.eclipse.edc.spi.response.StatusResult;

import java.util.Set;

import static org.eclipse.edc.spi.response.ResponseStatus.FATAL_ERROR;

/**
 * The telemetry service has no data plane and starts no transfer, but the control-plane extensions it loads
 * require a {@link DataFlowController} since EDC 0.16. This one handles nothing and refuses everything.
 */
class NoDataFlowController implements DataFlowController {

    private static final String MESSAGE = "The telemetry service has no data plane";

    @Override
    public boolean canHandle(TransferProcess transferProcess) {
        return false;
    }

    @Override
    public StatusResult<DataFlowResponse> prepare(TransferProcess transferProcess, Policy policy) {
        return StatusResult.failure(FATAL_ERROR, MESSAGE);
    }

    @Override
    public StatusResult<DataFlowResponse> start(TransferProcess transferProcess, Policy policy) {
        return StatusResult.failure(FATAL_ERROR, MESSAGE);
    }

    @Override
    public StatusResult<Void> suspend(TransferProcess transferProcess) {
        return StatusResult.failure(FATAL_ERROR, MESSAGE);
    }

    @Override
    public StatusResult<DataFlowResponse> resume(TransferProcess transferProcess) {
        return StatusResult.failure(FATAL_ERROR, MESSAGE);
    }

    @Override
    public StatusResult<Void> terminate(TransferProcess transferProcess) {
        return StatusResult.failure(FATAL_ERROR, MESSAGE);
    }

    @Override
    public StatusResult<Void> started(TransferProcess transferProcess) {
        return StatusResult.failure(FATAL_ERROR, MESSAGE);
    }

    @Override
    public StatusResult<Void> completed(TransferProcess transferProcess) {
        return StatusResult.failure(FATAL_ERROR, MESSAGE);
    }

    @Override
    public Set<String> transferTypesFor(Asset asset) {
        return Set.of();
    }

    @Override
    public Set<String> transferTypesFor(String assetId) {
        return Set.of();
    }
}
