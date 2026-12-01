package org.eclipse.dse.migration.flyway;

import org.eclipse.edc.junit.annotations.ComponentTest;
import org.eclipse.edc.spi.monitor.Monitor;
import org.eclipse.edc.spi.persistence.EdcPersistenceException;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import javax.sql.DataSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ComponentTest
class PostgresMigrationBarrierTest {

    private final Monitor monitor = mock();
    private final MigrationBarrier barrier = new MigrationBarrier(monitor);

    @Test
    void blockUntilSiblingsFinishNonSharedMigrations_releasesOnceEveryExpectedModuleHasSignaled() throws Exception {
        var database = PostgresTestDatabase.createEmpty();
        var expected = Set.of("control-plane", "data-plane");
        var executor = Executors.newFixedThreadPool(2);

        try {
            Callable<Void> controlPlane = () -> {
                barrier.blockUntilSiblingsFinishNonSharedMigrations(database.dataSource(), "control-plane", expected, Duration.ofSeconds(10));
                return null;
            };
            Callable<Void> dataPlane = () -> {
                barrier.blockUntilSiblingsFinishNonSharedMigrations(database.dataSource(), "data-plane", expected, Duration.ofSeconds(10));
                return null;
            };

            List<Future<Void>> results = executor.invokeAll(List.of(controlPlane, dataPlane));
            // get() rethrows if either call failed or timed out.
            assertThat(results).hasSize(2).allSatisfy(result -> assertThatCode(result::get).doesNotThrowAnyException());
            assertThat(signaledModules(database.dataSource())).containsExactlyInAnyOrder("control-plane", "data-plane");
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void blockUntilSiblingsFinishNonSharedMigrations_survivesManyRuntimesRacingToCreateTheTable() throws Exception {
        var database = PostgresTestDatabase.createEmpty();
        var modules = IntStream.range(0, 8).mapToObj(i -> "module-" + i).toList();
        var expected = Set.copyOf(modules);
        var executor = Executors.newFixedThreadPool(modules.size());

        try {
            List<Callable<Void>> calls = modules.stream().<Callable<Void>>map(module -> () -> {
                barrier.blockUntilSiblingsFinishNonSharedMigrations(database.dataSource(), module, expected, Duration.ofSeconds(10));
                return null;
            }).toList();

            List<Future<Void>> results = executor.invokeAll(calls);
            assertThat(results).hasSize(modules.size()).allSatisfy(result -> assertThatCode(result::get).doesNotThrowAnyException());
            assertThat(signaledModules(database.dataSource())).containsExactlyInAnyOrderElementsOf(modules);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void blockUntilSiblingsFinishNonSharedMigrations_timesOut_whenAnExpectedModuleNeverSignals() throws Exception {
        var database = PostgresTestDatabase.createEmpty();

        assertThatExceptionOfType(EdcPersistenceException.class)
                .isThrownBy(() -> barrier.blockUntilSiblingsFinishNonSharedMigrations(
                        database.dataSource(), "control-plane", Set.of("control-plane", "data-plane"), Duration.ofMillis(600)))
                .withMessageContaining("data-plane");
        // The signal must survive the timeout: a sibling booting later still has to see it.
        assertThat(signaledModules(database.dataSource())).containsExactly("control-plane");
    }

    @Test
    void blockUntilSiblingsFinishNonSharedMigrations_returnsImmediately_whenThisModuleIsAllThatsExpected() throws Exception {
        var database = PostgresTestDatabase.createEmpty();

        assertThatCode(() -> barrier.blockUntilSiblingsFinishNonSharedMigrations(
                database.dataSource(), "control-plane", Set.of("control-plane"), Duration.ofSeconds(1)))
                .doesNotThrowAnyException();
        assertThat(signaledModules(database.dataSource())).containsExactly("control-plane");
        verify(monitor).info(contains("satisfied"));
        // "waiting for ..." is only logged from inside the polling loop.
        verify(monitor, never()).debug(anyString());
    }

    private Set<String> signaledModules(DataSource dataSource) throws SQLException {
        var modules = new HashSet<String>();
        try (var connection = dataSource.getConnection();
                var statement = connection.createStatement();
                var rows = statement.executeQuery("SELECT module_name FROM dse_migration_barrier")) {
            while (rows.next()) {
                modules.add(rows.getString(1));
            }
        }
        return modules;
    }
}
