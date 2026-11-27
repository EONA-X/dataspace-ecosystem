package org.eclipse.edc.util;

import jakarta.json.Json;
import org.eclipse.edc.jsonld.TitaniumJsonLd;
import org.eclipse.edc.spi.monitor.Monitor;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.edc.jsonld.spi.Namespaces.DSPACE_2025_1_IRI;
import static org.eclipse.edc.jsonld.spi.Namespaces.DSPACE_PREFIX;
import static org.mockito.Mockito.mock;

class VcCatalogInitializerTest {

    private static final String SCOPE = "catalog-filter-test";

    @Test
    void dspacePrefix_isRegisteredOnTheDsp2025Namespace() {
        var jsonLd = new TitaniumJsonLd(mock(Monitor.class));
        VcCatalogInitializer.registerNamespaces(jsonLd, SCOPE);
        var expanded = Json.createObjectBuilder()
                .add(DSPACE_2025_1_IRI + "participantId", Json.createArrayBuilder()
                        .add(Json.createObjectBuilder().add("@value", "did:web:example")))
                .build();

        var compacted = jsonLd.compact(expanded, SCOPE);

        assertThat(compacted.succeeded()).isTrue();
        assertThat(compacted.getContent().keySet()).contains(DSPACE_PREFIX + ":participantId");
    }
}
