package org.eclipse.dse.migration.flyway;

import org.eclipse.edc.junit.annotations.ComponentTest;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code V20260801.0} must give the frozen 0.14 baseline its provisioner columns back only while that baseline is
 * still pending. On a database that already ran it, bringing them back would undo what EDC 0.16 dropped.
 * <p>
 * The script is executed directly, with a minimal stand-in for Flyway's history table: it only reads
 * {@code version} and {@code success}.
 */
@ComponentTest
class PostgresRestoreDroppedColumnsTest {

    private static final String MARKER = "restore_dropped_columns_for_baseline";

    private static final String HISTORY_TABLE = "CREATE TABLE flyway_schema_history (version VARCHAR(50), success BOOLEAN NOT NULL);";

    private static final String[] DROPPED_COLUMNS = {
            "edc_transfer_process.resource_manifest",
            "edc_transfer_process.provisioned_resource_set",
            "edc_transfer_process.deprovisioned_resources"
    };

    @Test
    void baselinePending_putsTheDroppedColumnsBack() {
        var database = PostgresTestDatabase.createWith("fixtures/schema-0.16.sql");
        database.execute(HISTORY_TABLE);

        database.execute(script());

        assertThat(database.columnNames()).contains(DROPPED_COLUMNS);
    }

    @Test
    void baselineAlreadyApplied_leavesTheDatabaseAlone() {
        var database = PostgresTestDatabase.createWith("fixtures/schema-0.16.sql");
        database.execute(HISTORY_TABLE + "INSERT INTO flyway_schema_history VALUES ('20260801.1', true);");
        var columns = database.columns();

        database.execute(script());

        assertThat(database.columnNames()).doesNotContain(DROPPED_COLUMNS);
        assertThat(database.columns()).containsExactlyElementsOf(columns);
    }

    @Test
    void failedBaselineInTheHistory_doesNotCountAsApplied() {
        var database = PostgresTestDatabase.createWith("fixtures/schema-0.16.sql");
        database.execute(HISTORY_TABLE + "INSERT INTO flyway_schema_history VALUES ('20260801.1', false);");

        database.execute(script());

        assertThat(database.columnNames()).contains(DROPPED_COLUMNS);
    }

    @Test
    void replayingTheScript_changesNothing() {
        var database = PostgresTestDatabase.createWith("fixtures/schema-0.16.sql");
        database.execute(HISTORY_TABLE);
        database.execute(script());
        var columns = database.columns();

        database.execute(script());

        assertThat(database.columns()).containsExactlyElementsOf(columns);
    }

    private String script() {
        var scripts = MigrationScripts.all().stream()
                .filter(path -> path.getFileName().toString().contains(MARKER))
                .toList();
        assertThat(scripts).describedAs("the restore script").hasSize(1);
        return read(scripts.get(0));
    }

    private String read(Path script) {
        try {
            return Files.readString(script);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
