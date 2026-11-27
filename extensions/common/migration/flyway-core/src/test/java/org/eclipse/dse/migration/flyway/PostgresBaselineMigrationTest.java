package org.eclipse.dse.migration.flyway;

import org.eclipse.edc.junit.annotations.ComponentTest;
import org.eclipse.edc.spi.monitor.Monitor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * Checks the claim ticket #605 rests on: with {@code edc.sql.schema.autocreate=false}, flyway alone
 * (via the {@code V20260801.1__baseline_edc_0_14_0.sql} scripts) must produce exactly what
 * {@code SqlSchemaBootstrapper} used to produce, and must be a safe no-op on a database that already
 * has it.
 * <p>
 * This is deliberately scoped to the 0.14.0 baseline only ({@link MigrationScripts#baseline()}): the later
 * migrations are checked against their own fixtures in {@link PostgresFlywayMigrationTest} and the
 * {@code PostgresEdc0*MigrationTest} classes.
 */
@ComponentTest
class PostgresBaselineMigrationTest {

    private static final String PARTICIPANT_ID = "did:web:example:eonax";
    private static final List<String> ALL_LOCATIONS = MigrationScripts.locations();
    private static final List<String> CONTROL_PLANE_LOCATIONS = MigrationScripts.locationsOf("shared", "control-plane");
    private static final List<String> DATA_PLANE_LOCATIONS = MigrationScripts.locationsOf("shared", "data-plane");
    private static final List<String> CONTROL_PLANE_OWN_LOCATIONS = MigrationScripts.locationsOf("control-plane");
    private static final List<String> DATA_PLANE_OWN_LOCATIONS = MigrationScripts.locationsOf("data-plane");
    private static final int TOTAL_MIGRATIONS = MigrationScripts.all().size();
    private static final int CONTROL_PLANE_MIGRATIONS = MigrationScripts.in("shared", "control-plane").size();
    private static final int DATA_PLANE_MIGRATIONS = MigrationScripts.in("shared", "data-plane").size();
    private static final int SHARED_MIGRATIONS = MigrationScripts.in("shared").size();

    /**
     * DSE's own tables, which the baseline creates but the upstream fixture does not hold.
     */
    private static final Set<String> DSE_TABLES = Set.of("domain_attestation", "membership_attestation", "edc_agreement_retirement");

    @TempDir
    private Path baselineDirectory;

    private final Monitor monitor = mock();

    /**
     * The baseline must produce the same schema on an empty database as the upstream DDL the fixture
     * captures -- proving flyway alone reproduces what the bootstrapper used to create.
     */
    @Test
    void emptyDatabase_getsTheSame014Schema_asTheUpstreamFixture() {
        var migrated = PostgresTestDatabase.createEmpty();
        var reference = PostgresTestDatabase.createWith("fixtures/schema-0.14.sql");

        migrate(migrated, baselineLocation());

        // The fixture holds the upstream tables only: the baseline also creates three DSE tables.
        assertThat(migrated.columns()).containsAll(reference.columns());
        assertThat(migrated.constraints()).containsAll(reference.constraints());
        assertThat(migrated.indexes()).containsAll(reference.indexes());
        assertThat(tablesAddedTo(reference, migrated)).containsExactlyInAnyOrderElementsOf(DSE_TABLES);
    }

    /**
     * A production database autocreated under the old {@code autocreate=true} regime already has this
     * schema. The baseline must be a no-op on it, not fail on tables it did not expect.
     */
    @Test
    void existingDatabase_isUnchanged() {
        var database = PostgresTestDatabase.createWith("fixtures/schema-0.14.sql");
        var columnsBefore = database.columns();
        var constraintsBefore = database.constraints();

        var applied = migrate(database, baselineLocation());

        assertThat(applied).isEqualTo(MigrationScripts.baseline().size());
        assertThat(database.columns()).containsAll(columnsBefore);
        assertThat(database.constraints()).containsAll(constraintsBefore);
        assertThat(columnsAdded(columnsBefore, database)).allMatch(column -> DSE_TABLES.contains(tableOf(column)));
    }

    /**
     * A fresh install with {@code edc.sql.schema.autocreate=true}: the runtime creates the latest schema first,
     * then Flyway replays every migration from the 0.14 baseline on top of it.
     */
    @Test
    void databaseAutocreatedWithTheLatestSchema_migrates_andKeepsThatSchema() {
        var autocreated = PostgresTestDatabase.createWithCurrentSchema();
        var reference = PostgresTestDatabase.createWithCurrentSchema();

        migrate(autocreated);

        // The fixture holds the upstream tables only: DSE adds a few of its own, hence containsAll.
        assertThat(autocreated.columns()).containsAll(reference.columns());
        assertThat(autocreated.constraints()).containsAll(reference.constraints());
        assertThat(autocreated.indexes()).containsAll(reference.indexes());
        assertThat(autocreated.columnNames()).doesNotContain("edc_transfer_process.resource_manifest");
    }

    @Test
    void rerunningMigrations_appliesNothing() {
        var database = PostgresTestDatabase.createEmpty();

        var first = migrate(database);
        var columnsAfterFirstRun = database.columns();
        var second = migrate(database);

        assertThat(first).isEqualTo(TOTAL_MIGRATIONS);
        assertThat(second).isZero();
        assertThat(database.columns()).containsExactlyElementsOf(columnsAfterFirstRun);
    }

    /**
     * control-plane and data-plane share one database, both declare {@code edc_lease}, and boot
     * concurrently with no ordering guarantee between them -- the exact race that broke a real
     * playground upgrade (ticket #605): whichever runtime reached the shared reshape first left the
     * other's still-pending baseline unable to create its inline FK into {@code edc_lease} (the
     * reshape replaces its single-column primary key with a composite one). Neither runtime knows
     * the other is even sharing this database up front, so avoiding the race only works if each one
     * finishes its own migrations before either applies the shared set -- see the barrier this test
     * exercises via {@link #migrateWithBarrier}.
     */
    @Test
    void controlPlaneAndDataPlane_shareOneDatabase_withoutCorruption() throws Exception {
        var shared = PostgresTestDatabase.createEmpty();
        var expectedModules = Set.of("control-plane", "data-plane");
        var barrierTimeout = Duration.ofSeconds(10);
        var executor = Executors.newFixedThreadPool(2);

        try {
            Callable<Integer> controlPlaneBoot = () -> migrateWithBarrier(
                    shared, CONTROL_PLANE_OWN_LOCATIONS, CONTROL_PLANE_LOCATIONS, "control-plane", expectedModules, barrierTimeout);
            Callable<Integer> dataPlaneBoot = () -> migrateWithBarrier(
                    shared, DATA_PLANE_OWN_LOCATIONS, DATA_PLANE_LOCATIONS, "data-plane", expectedModules, barrierTimeout);

            List<Future<Integer>> results = executor.invokeAll(List.of(controlPlaneBoot, dataPlaneBoot));
            var applied = 0;
            for (Future<Integer> result : results) {
                applied += result.get();
            }

            // The shared set is applied exactly once between the two, same as a single full boot --
            // the barrier guarantees both own migrations finish before either reaches it.
            assertThat(applied).isEqualTo(CONTROL_PLANE_MIGRATIONS + DATA_PLANE_MIGRATIONS - SHARED_MIGRATIONS);
            assertThat(shared.historyRowCount()).isEqualTo(CONTROL_PLANE_MIGRATIONS + DATA_PLANE_MIGRATIONS - SHARED_MIGRATIONS);
        } finally {
            executor.shutdownNow();
        }
    }

    /**
     * Two runtimes sharing one database boot at the same time. They serialise on the Flyway lock;
     * between them the migration must be applied exactly once, and neither boot may fail.
     */
    @Test
    void concurrentRuntimes_shareOneHistory_withoutCorruption() throws Exception {
        var database = PostgresTestDatabase.createEmpty();
        var executor = Executors.newFixedThreadPool(2);

        try {
            Callable<Integer> boot = () -> migrate(database);
            List<Future<Integer>> results = executor.invokeAll(List.of(boot, boot));

            var applied = 0;
            for (Future<Integer> result : results) {
                applied += result.get();
            }
            assertThat(applied).isEqualTo(TOTAL_MIGRATIONS);
            // No baseline row: the database started truly empty, with nothing to baseline against.
            assertThat(database.historyRowCount()).isEqualTo(TOTAL_MIGRATIONS);
        } finally {
            executor.shutdownNow();
        }
    }

    /**
     * Flyway locations are directories of scripts, and the baseline shares its directories with the later
     * migrations: copy it apart so that only the baseline is applied.
     */
    private List<String> baselineLocation() {
        try {
            for (var script : MigrationScripts.baseline()) {
                Files.copy(script, baselineDirectory.resolve(script.getFileName()));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return List.of(MigrationScripts.location(baselineDirectory));
    }

    private static Set<String> tablesAddedTo(PostgresTestDatabase reference, PostgresTestDatabase migrated) {
        return columnsAdded(reference.columns(), migrated).stream().map(PostgresBaselineMigrationTest::tableOf)
                .collect(Collectors.toSet());
    }

    private static List<String> columnsAdded(List<String> before, PostgresTestDatabase database) {
        return database.columns().stream().filter(column -> !before.contains(column)).toList();
    }

    private static String tableOf(String column) {
        return column.substring(0, column.indexOf('.'));
    }

    private int migrate(PostgresTestDatabase database) {
        return migrate(database, ALL_LOCATIONS);
    }

    private int migrate(PostgresTestDatabase database, List<String> locations) {
        return new FlywayMigrationRunner(monitor, 100)
                .migrate("test", database.dataSource(), locations,
                        Map.of(FlywayMigrationExtension.PARTICIPANT_CONTEXT_ID_PLACEHOLDER, PARTICIPANT_ID))
                .migrationsExecuted;
    }

    /**
     * Mirrors the two-phase flow {@code FlywayMigrationExtension.prepare()} runs when
     * {@code edc.migration.barrier.expected-modules} is set: this runtime's own (non-shared)
     * migrations, then a wait for every name in {@code expectedModules}, then the full set --
     * shared migrations included, applied by whichever caller gets there first.
     */
    private int migrateWithBarrier(PostgresTestDatabase database, List<String> ownLocations, List<String> allLocations,
                                    String thisModule, Set<String> expectedModules, Duration timeout) {
        var runner = new FlywayMigrationRunner(monitor, 100);
        var placeholders = Map.of(FlywayMigrationExtension.PARTICIPANT_CONTEXT_ID_PLACEHOLDER, PARTICIPANT_ID);

        var ownApplied = runner.migrate("test", database.dataSource(), ownLocations, placeholders).migrationsExecuted;
        new MigrationBarrier(monitor).blockUntilSiblingsFinishNonSharedMigrations(database.dataSource(), thisModule, expectedModules, timeout);
        var totalApplied = runner.migrate("test", database.dataSource(), allLocations, placeholders).migrationsExecuted;

        return ownApplied + totalApplied;
    }
}
