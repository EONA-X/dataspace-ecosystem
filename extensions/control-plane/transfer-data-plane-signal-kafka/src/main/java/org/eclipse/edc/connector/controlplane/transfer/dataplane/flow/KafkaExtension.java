package org.eclipse.edc.connector.controlplane.transfer.dataplane.flow;

import org.eclipse.edc.connector.controlplane.asset.spi.index.AssetIndex;
import org.eclipse.edc.connector.controlplane.transfer.spi.flow.DataFlowController;
import org.eclipse.edc.runtime.metamodel.annotation.Inject;
import org.eclipse.edc.runtime.metamodel.annotation.Provider;
import org.eclipse.edc.spi.system.ServiceExtension;

/**
 * Service extension that routes Kafka broker transfers to the Kafka flow controller.
 */
public class KafkaExtension implements ServiceExtension {

    public static final String KAFKA_STREAM_EXTENSION = "Kafka stream extension";

    @Inject
    private DataFlowController delegate;

    @Inject
    private AssetIndex assetIndex;

    @Override
    public String name() {
        return KAFKA_STREAM_EXTENSION;
    }

    /**
     * Replaces the runtime's controller with a router in front of it; EDC logs a "service replaced" warning at boot.
     */
    @Provider
    public DataFlowController dataFlowController() {
        return new KafkaRoutingFlowController(new KafkaFlowController(assetIndex), delegate);
    }
}
