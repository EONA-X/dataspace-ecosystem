package org.eclipse.dse.migration.controlplane;

import org.eclipse.dse.migration.spi.MigrationRegistry;
import org.eclipse.dse.migration.spi.MigrationSet;
import org.eclipse.edc.runtime.metamodel.annotation.Extension;
import org.eclipse.edc.runtime.metamodel.annotation.Inject;
import org.eclipse.edc.runtime.metamodel.annotation.Setting;
import org.eclipse.edc.spi.system.ServiceExtension;
import org.eclipse.edc.spi.system.ServiceExtensionContext;
import org.eclipse.edc.transaction.datasource.spi.DataSourceRegistry;

import static org.eclipse.dse.migration.controlplane.ControlPlaneMigrationExtension.EXTENSION_NAME;

/**
 * Contributes the migrations for the control-plane store tables. Objects shared with other modules
 * ({@code edc_lease}) live in the shared migration module, not here.
 */
@Extension(value = EXTENSION_NAME, categories = { "sql", "persistence", "storage" })
public class ControlPlaneMigrationExtension implements ServiceExtension {

    public static final String EXTENSION_NAME = "Control Plane Database Migration";

    private static final String LOCATION = "classpath:db/migration/control-plane";

    @Setting(description = "The datasource the control-plane migrations are applied to",
            defaultValue = DataSourceRegistry.DEFAULT_DATASOURCE, key = "edc.migration.datasource.controlplane", required = false)
    private String dataSourceName;

    @Inject
    private MigrationRegistry migrationRegistry;

    @Override
    public String name() {
        return EXTENSION_NAME;
    }

    @Override
    public void initialize(ServiceExtensionContext context) {
        migrationRegistry.register(new MigrationSet(EXTENSION_NAME, dataSourceName, LOCATION, false));
    }
}
