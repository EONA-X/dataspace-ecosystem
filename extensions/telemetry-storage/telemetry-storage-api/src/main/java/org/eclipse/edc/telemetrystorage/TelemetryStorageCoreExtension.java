package org.eclipse.edc.telemetrystorage;

import org.eclipse.dse.spi.telemetrystorage.TelemetryEventStore;
import org.eclipse.edc.runtime.metamodel.annotation.Extension;
import org.eclipse.edc.runtime.metamodel.annotation.Inject;
import org.eclipse.edc.spi.monitor.Monitor;
import org.eclipse.edc.spi.system.ServiceExtension;
import org.eclipse.edc.spi.system.ServiceExtensionContext;
import org.eclipse.edc.telemetrystorage.api.TelemetryStorageApiController;
import org.eclipse.edc.web.spi.WebService;


@Extension(value = TelemetryStorageCoreExtension.EXTENSION_NAME)
public class TelemetryStorageCoreExtension implements ServiceExtension {

    public static final String EXTENSION_NAME = "Telemetry Storage Service Core";

    @Inject
    private WebService webService;
    @Inject
    private TelemetryEventStore telemetryEventStore;
    @Inject
    private Monitor monitor;

    @Override
    public String name() {
        return EXTENSION_NAME;
    }

    @Override
    public void initialize(ServiceExtensionContext context) {

        webService.registerResource(new TelemetryStorageApiController(telemetryEventStore, monitor));
    }

}