package org.eclipse.dse.migration.flyway;

import org.eclipse.edc.junit.annotations.ComponentTest;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The EDC 0.17 to 0.18 steps (control-plane schema, DID document endpoints), applied to a database that already holds 0.17 data.
 * <p>
 * The scripts are executed directly rather than through Flyway, as in {@link PostgresEdc017MigrationTest}:
 * what is under test is the SQL of the 0.18 scripts.
 */
@ComponentTest
class PostgresEdc018MigrationTest {

    private static final String MARKER = "edc_0_18_";

    private static final String DID_INSERT = """
            INSERT INTO did_resources (did, create_timestamp, state_timestamp, state, did_document, participant_context_id)
            VALUES ('%s', 1, 1, 300, '%s', '%s');
            """;

    @Test
    void migrated017Database_endsOnTheSameSchemaAsFresh018Database() {
        var migrated = PostgresTestDatabase.createWith("fixtures/schema-0.17.sql");
        var fresh = PostgresTestDatabase.createWith("fixtures/schema-0.18.sql");

        migrate(migrated);

        assertThat(migrated.columns()).containsExactlyElementsOf(fresh.columns());
        assertThat(migrated.constraints()).containsExactlyElementsOf(fresh.constraints());
        assertThat(migrated.indexes()).containsExactlyElementsOf(fresh.indexes());
    }

    @Test
    void existingTransfers_keepTheirRows_andAreNotDataAddressOwners() {
        var database = PostgresTestDatabase.createWith("fixtures/schema-0.17.sql");
        database.execute("""
                INSERT INTO edc_transfer_process (transferprocess_id, type, state, created_at, updated_at, participant_context_id)
                VALUES ('transfer-1', 'CONSUMER', 600, 1, 1, 'participant-1'),
                       ('transfer-2', 'PROVIDER', 800, 1, 1, 'participant-1');
                """);

        migrate(database);

        assertThat(database.rowCounts()).contains("edc_transfer_process 2");
        assertThat(database.query("SELECT data_address_owner::text FROM edc_transfer_process ORDER BY transferprocess_id"))
                .containsExactly("false", "false");
    }

    @Test
    void replayingTheScripts_changesNothing() {
        var database = PostgresTestDatabase.createWith("fixtures/schema-0.17.sql");
        database.execute("""
                INSERT INTO edc_transfer_process (transferprocess_id, type, state, created_at, updated_at, participant_context_id)
                VALUES ('transfer-1', 'CONSUMER', 600, 1, 1, 'participant-1');
                """);
        migrate(database);
        database.execute("UPDATE edc_transfer_process SET data_address_owner = TRUE");
        var columns = database.columns();
        var rows = database.rowCounts();

        migrate(database);

        assertThat(database.columns()).containsExactlyElementsOf(columns);
        assertThat(database.rowCounts()).containsExactlyElementsOf(rows);
        assertThat(database.query("SELECT data_address_owner::text FROM edc_transfer_process"))
                .describedAs("a replay must not reset a value 0.18 stored")
                .containsExactly("true");
    }

    @Test
    void freshly018Database_isLeftAlone() {
        var database = PostgresTestDatabase.createWith("fixtures/schema-0.18.sql");
        database.execute("""
                INSERT INTO edc_transfer_process (transferprocess_id, type, state, created_at, updated_at, participant_context_id, data_address_owner)
                VALUES ('transfer-1', 'PROVIDER', 800, 1, 1, 'participant-1', TRUE);
                """);
        var columns = database.columns();

        migrate(database);

        assertThat(database.columns()).containsExactlyElementsOf(columns);
        assertThat(database.query("SELECT data_address_owner::text FROM edc_transfer_process"))
                .containsExactly("true");
    }

    @Test
    void didDocuments_pointTheIssuerServiceEndpointAtV1beta_andKeepEverythingElse() {
        var database = PostgresTestDatabase.createWith("fixtures/schema-0.17.sql");
        database.execute(DID_INSERT.formatted("did:web:one", endpoints("v1alpha"), "did:web:one"));
        database.execute("""
                INSERT INTO did_resources (did, create_timestamp, state_timestamp, state, did_document, participant_context_id)
                VALUES ('did:web:two', 1, 1, 300, '{"service":[]}', NULL);
                """);

        migrate(database);

        assertThat(database.query("SELECT did_document::jsonb -> 'service' -> 1 ->> 'serviceEndpoint' FROM did_resources WHERE did = 'did:web:one'"))
                .containsExactly("http://host/is/issuance/v1beta/participants/did:web:one");
        assertThat(database.query("SELECT did_document::jsonb -> 'service' -> 0 ->> 'serviceEndpoint' FROM did_resources WHERE did = 'did:web:one'"))
                .describedAs("the credential service endpoint has no version to change")
                .containsExactly("http://host/ih/credentials/v1/participants/did:web:one");
        assertThat(database.query("SELECT did_document::jsonb -> 'service' -> 2 ->> 'serviceEndpoint' FROM did_resources WHERE did = 'did:web:one'"))
                .describedAs("the catalog service endpoint is not a participant endpoint")
                .containsExactly("http://host/catalog/v1alpha/catalog/query");
        assertThat(database.query("SELECT did_document::text FROM did_resources WHERE did = 'did:web:two'"))
                .containsExactly("{\"service\":[]}");
    }

    @Test
    void didDocumentsAlreadyOnV1beta_areLeftAlone_onReplay() {
        var database = PostgresTestDatabase.createWith("fixtures/schema-0.17.sql");
        database.execute(DID_INSERT.formatted("did:web:one", endpoints("v1alpha"), "did:web:one"));

        migrate(database);
        migrate(database);

        assertThat(database.query("SELECT did_document::jsonb -> 'service' -> 1 ->> 'serviceEndpoint' FROM did_resources"))
                .containsExactly("http://host/is/issuance/v1beta/participants/did:web:one");
    }

    private static String endpoints(String issuanceVersion) {
        return """
                {"service":[{"type":"CredentialService","serviceEndpoint":"http://host/ih/credentials/v1/participants/did:web:one"},\
                {"type":"IssuerService","serviceEndpoint":"http://host/is/issuance/%s/participants/did:web:one"},\
                {"type":"FederatedCatalogService","serviceEndpoint":"http://host/catalog/v1alpha/catalog/query"}]}""".formatted(issuanceVersion);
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
        assertThat(scripts).describedAs("the 0.18 migration scripts").hasSize(2);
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
