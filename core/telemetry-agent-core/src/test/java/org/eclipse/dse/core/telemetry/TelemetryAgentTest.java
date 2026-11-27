package org.eclipse.dse.core.telemetry;

import org.eclipse.dse.edc.spi.telemetryagent.TelemetryRecord;
import org.eclipse.dse.edc.spi.telemetryagent.TelemetryRecordPublisher;
import org.eclipse.dse.edc.spi.telemetryagent.TelemetryRecordPublisherFactory;
import org.eclipse.dse.edc.spi.telemetryagent.TelemetryRecordStates;
import org.eclipse.dse.edc.spi.telemetryagent.TelemetryRecordStore;
import org.eclipse.edc.spi.iam.TokenRepresentation;
import org.eclipse.edc.spi.monitor.Monitor;
import org.eclipse.edc.spi.result.StoreResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TelemetryAgentTest {

    private final Monitor monitor = mock();
    private final TelemetryRecordStore store = mock();
    private final TelemetryRecordPublisher publisher = mock();
    private final TelemetryRecordPublisherFactory publisherFactory = mock();
    private final TokenCache cache = new TokenCache();
    private TelemetryAgent agent;

    @BeforeEach
    void setUp() {
        cache.save(TokenRepresentation.Builder.newInstance().token("sas-token").build());
        when(publisherFactory.createClient(any())).thenReturn(publisher);
        when(publisher.sendRecord(any())).thenReturn(true);
        agent = TelemetryAgent.Builder.newInstance()
                .monitor(monitor)
                .store(store)
                .publisherFactory(publisherFactory)
                .credentialsCache(cache)
                .waitStrategy(() -> 50L)
                .build();
    }

    @AfterEach
    void tearDown() {
        agent.stop();
    }

    @Test
    void sentRecord_updateRefusedBecauseAnotherRuntimeHoldsTheLease_isLoggedNotLost() {
        var record = TelemetryRecord.Builder.newInstance().type("Type").id("record-1").build();
        // one batch only: a second iteration would send the same record again
        when(store.nextNotLeased(any(Integer.class), any())).thenReturn(List.of(record)).thenReturn(List.of());
        when(store.save(any())).thenReturn(StoreResult.alreadyLeased("Current runtime does not hold the lease"));

        agent.start();

        await().untilAsserted(() -> verify(monitor, atLeastOnce()).warning(contains("record-1 was sent but not marked as completed")));
    }

    @Test
    void sentRecord_updateSucceeds_noWarning() {
        var record = TelemetryRecord.Builder.newInstance().type("Type").id("record-2").build();
        when(store.nextNotLeased(any(Integer.class), any())).thenReturn(List.of(record)).thenReturn(List.of());
        when(store.save(any())).thenReturn(StoreResult.success());

        agent.start();

        await().untilAsserted(() -> verify(store).save(any()));
        verify(monitor, never()).warning(contains("not marked as completed"));
        assertThat(record.getState()).isEqualTo(TelemetryRecordStates.SENT.code());
    }
}
