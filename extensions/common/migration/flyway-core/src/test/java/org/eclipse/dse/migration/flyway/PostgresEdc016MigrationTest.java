package org.eclipse.dse.migration.flyway;

import org.eclipse.edc.junit.annotations.ComponentTest;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The EDC 0.15 to 0.16 step, applied to a database that already holds 0.15 data.
 * <p>
 * The scripts are executed directly rather than through Flyway: what is under test here is the SQL of the
 * 0.16 scripts.
 */
@ComponentTest
class PostgresEdc016MigrationTest {

    private static final String MARKER = "edc_0_16_";

    private static final String TRANSFER_PROCESS_INSERT = """
            INSERT INTO edc_transfer_process (transferprocess_id, type, state, created_at, updated_at,
                                              participant_context_id, resource_manifest, provisioned_resource_set,
                                              deprovisioned_resources)
            VALUES ('%s', 'CONSUMER', 600, 1, 1, 'participant-1', %s, %s, %s);
            """;

    @Test
    void migrated015Database_endsOnTheSameSchemaAsFresh016Database() {
        var migrated = PostgresTestDatabase.createWith("fixtures/schema-0.15.sql");
        var fresh = PostgresTestDatabase.createWith("fixtures/schema-0.16.sql");

        migrate(migrated);

        assertThat(migrated.columns()).containsExactlyElementsOf(fresh.columns());
        assertThat(migrated.constraints()).containsExactlyElementsOf(fresh.constraints());
        assertThat(migrated.indexes()).containsExactlyElementsOf(fresh.indexes());
    }

    @Test
    void participantContext_getsItsIdentityFromTheDid_andKeepsTheFieldsThatMoveToProperties() {
        var database = PostgresTestDatabase.createWith("fixtures/schema-0.15.sql");
        database.execute("""
                INSERT INTO participant_context (participant_context_id, created_date, state, api_token_alias, did, roles, properties)
                VALUES ('pc-1', 1, 1, 'alias-1', 'did:web:example:one', '["admin","provisioner"]', '{"clientSecret":"secret-1"}'),
                       ('pc-2', 1, 1, 'alias-2', 'did:web:example:two', NULL, NULL);
                """);

        migrate(database);

        assertThat(database.query("""
                SELECT participant_context_id || '|' || identity || '|' || (properties::jsonb ->> 'apiTokenAlias')
                       || '|' || (properties::jsonb -> 'roles')::text
                       || '|' || COALESCE(properties::jsonb ->> 'clientSecret', '-')
                FROM participant_context ORDER BY 1"""))
                .containsExactly(
                        "pc-1|did:web:example:one|alias-1|[\"admin\", \"provisioner\"]|secret-1",
                        "pc-2|did:web:example:two|alias-2|[]|-");
        assertThat(database.rowCounts()).contains("participant_context 2");
    }

    @Test
    void participantContextStates_moveFromTheOldCodesToTheNewOnes() {
        var database = PostgresTestDatabase.createWith("fixtures/schema-0.15.sql");
        database.execute("""
                INSERT INTO participant_context (participant_context_id, created_date, state, api_token_alias, did)
                VALUES ('pc-created', 1, 0, 'a-1', 'did:web:example:created'),
                       ('pc-activated', 1, 1, 'a-2', 'did:web:example:activated'),
                       ('pc-deactivated', 1, 2, 'a-3', 'did:web:example:deactivated');
                """);

        migrate(database);

        assertThat(database.query("SELECT participant_context_id || '|' || state FROM participant_context ORDER BY 1"))
                .containsExactly("pc-activated|200", "pc-created|100", "pc-deactivated|300");
    }

    @Test
    void participantContextWithoutDid_stopsTheMigration_andLeavesTheTableUntouched() {
        var database = PostgresTestDatabase.createWith("fixtures/schema-0.15.sql");
        database.execute("""
                INSERT INTO participant_context (participant_context_id, created_date, state, api_token_alias, did)
                VALUES ('pc-1', 1, 1, 'alias-1', NULL);
                """);
        var columnsBefore = participantContextColumns(database);

        assertThatThrownBy(() -> migrate(database)).hasMessageContaining("no DID");

        // Only this table: the control-plane script ran before the failing one and is not rolled back with it.
        assertThat(participantContextColumns(database)).containsExactlyElementsOf(columnsBefore);
        assertThat(database.rowCounts()).contains("participant_context 1");
    }

    @Test
    void transferProcessesWithEmptyProvisioningData_loseTheColumnsButNotTheRows() {
        var database = PostgresTestDatabase.createWith("fixtures/schema-0.15.sql");
        database.execute(TRANSFER_PROCESS_INSERT.formatted("tp-1", "'{\"definitions\":[]}'", "'{\"resources\":[]}'", "'[]'"));
        database.execute(TRANSFER_PROCESS_INSERT.formatted("tp-2", "NULL", "NULL", "NULL"));

        migrate(database);

        assertThat(database.columnNames())
                .contains("edc_transfer_process.data_address_alias")
                .doesNotContain("edc_transfer_process.resource_manifest",
                        "edc_transfer_process.provisioned_resource_set",
                        "edc_transfer_process.deprovisioned_resources");
        assertThat(database.rowCounts()).contains("edc_transfer_process 2");
    }

    @Test
    void transferProcessWithProvisioningData_stopsTheMigration_insteadOfDiscardingIt() {
        var database = PostgresTestDatabase.createWith("fixtures/schema-0.15.sql");
        database.execute(TRANSFER_PROCESS_INSERT.formatted("tp-1",
                "'{\"definitions\":[{\"id\":\"definition-1\"}]}'", "NULL", "NULL"));

        assertThatThrownBy(() -> migrate(database)).hasMessageContaining("provisioning data");

        assertThat(database.columnNames()).contains("edc_transfer_process.resource_manifest");
        assertThat(database.rowCounts()).contains("edc_transfer_process 1");
    }

    @Test
    void replayingTheScripts_changesNothing() {
        var database = PostgresTestDatabase.createWith("fixtures/schema-0.15.sql");
        database.execute("""
                INSERT INTO participant_context (participant_context_id, created_date, state, api_token_alias, did, roles)
                VALUES ('pc-1', 1, 1, 'alias-1', 'did:web:example:one', '["admin"]');
                """);
        migrate(database);
        var columns = database.columns();
        var constraints = database.constraints();
        var identity = database.query("SELECT identity || '|' || state || '|' || properties::text FROM participant_context");

        migrate(database);

        assertThat(database.columns()).containsExactlyElementsOf(columns);
        assertThat(database.constraints()).containsExactlyElementsOf(constraints);
        assertThat(database.query("SELECT identity || '|' || state || '|' || properties::text FROM participant_context"))
                .containsExactlyElementsOf(identity);
    }

    @Test
    void freshly016Database_isLeftAlone() {
        var database = PostgresTestDatabase.createWith("fixtures/schema-0.16.sql");
        database.execute("""
                INSERT INTO participant_context (participant_context_id, identity, created_date, state, properties)
                VALUES ('pc-1', 'did:web:example:one', 1, 200, '{"apiTokenAlias":"alias-1","roles":["admin"]}');
                """);
        var columns = database.columns();

        migrate(database);

        assertThat(database.columns()).containsExactlyElementsOf(columns);
        assertThat(database.query("SELECT identity || '|' || (properties::jsonb ->> 'apiTokenAlias') || '|' || state FROM participant_context"))
                .containsExactly("did:web:example:one|alias-1|200");
    }

    private List<String> participantContextColumns(PostgresTestDatabase database) {
        return database.columnNames().stream().filter(column -> column.startsWith("participant_context.")).toList();
    }

    private void migrate(PostgresTestDatabase database) {
        for (Path script : scripts()) {
            database.execute(read(script));
        }
    }

    private List<Path> scripts() {
        var scripts = MigrationScripts.all().stream()
                .filter(script -> script.getFileName().toString().contains(MARKER))
                .toList();
        assertThat(scripts).describedAs("the 0.16 migration scripts").hasSize(3);
        return scripts;
    }

    private String read(Path script) {
        try {
            return Files.readString(script);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
