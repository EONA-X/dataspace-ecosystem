package org.eclipse.dse.migration.flyway;

import org.eclipse.edc.junit.annotations.ComponentTest;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The EDC 0.16 to 0.17 step, applied to a database that already holds 0.16 data.
 * <p>
 * The scripts are executed directly rather than through Flyway, as in {@link PostgresEdc016MigrationTest}:
 * what is under test is the SQL of the 0.17 scripts.
 */
@ComponentTest
class PostgresEdc017MigrationTest {

    private static final String MARKER = "edc_0_17_";

    private static final String DID_INSERT = """
            INSERT INTO did_resources (did, create_timestamp, state_timestamp, state, did_document, participant_context_id)
            VALUES ('%s', 1, 1, 300, '%s', '%s');
            """;

    @Test
    void migrated016Database_endsOnTheSameSchemaAsFresh017Database() {
        var migrated = PostgresTestDatabase.createWith("fixtures/schema-0.16.sql");
        var fresh = PostgresTestDatabase.createWith("fixtures/schema-0.17.sql");

        migrate(migrated);

        assertThat(migrated.columns()).containsExactlyElementsOf(fresh.columns());
        assertThat(migrated.constraints()).containsExactlyElementsOf(fresh.constraints());
        assertThat(migrated.indexes()).containsExactlyElementsOf(fresh.indexes());
    }

    @Test
    void existingAgreementsAndTransfers_keepTheirRows_andGetNoClaims() {
        var database = PostgresTestDatabase.createWith("fixtures/schema-0.16.sql");
        database.execute("""
                INSERT INTO edc_contract_agreement (agr_id, asset_id, agr_participant_context_id, agr_agreement_id)
                VALUES ('agreement-1', 'asset-1', 'participant-1', 'agreement-1');
                INSERT INTO edc_transfer_process (transferprocess_id, type, state, created_at, updated_at, participant_context_id)
                VALUES ('transfer-1', 'CONSUMER', 600, 1, 1, 'participant-1');
                """);

        migrate(database);

        assertThat(database.rowCounts()).contains("edc_contract_agreement 1", "edc_transfer_process 1");
        assertThat(database.query("SELECT COALESCE(claims::text, 'none') FROM edc_contract_agreement"))
                .containsExactly("none");
        assertThat(database.query("SELECT COALESCE(claims::text, 'none') FROM edc_transfer_process"))
                .containsExactly("none");
    }

    @Test
    void existingCredentialDefinitions_getAnEmptyAdditionalContext() {
        var database = PostgresTestDatabase.createWith("fixtures/schema-0.16.sql");
        database.execute("""
                INSERT INTO credential_definitions (id, participant_context_id, credential_type, validity, format, created_date)
                VALUES ('definition-1', 'participant-1', 'MembershipCredential', 3600, 'VC1_0_JWT', 1);
                """);

        migrate(database);

        assertThat(database.query("SELECT additional_context::text FROM credential_definitions"))
                .containsExactly("[]");
        assertThat(database.rowCounts()).contains("credential_definitions 1");
    }

    @Test
    void replayingTheScripts_changesNothing() {
        var database = PostgresTestDatabase.createWith("fixtures/schema-0.16.sql");
        database.execute("""
                INSERT INTO credential_definitions (id, participant_context_id, credential_type, validity, format, created_date)
                VALUES ('definition-1', 'participant-1', 'MembershipCredential', 3600, 'VC1_0_JWT', 1);
                """);
        migrate(database);
        var columns = database.columns();
        var constraints = database.constraints();
        var indexes = database.indexes();
        var rows = database.rowCounts();

        migrate(database);

        assertThat(database.columns()).containsExactlyElementsOf(columns);
        assertThat(database.constraints()).containsExactlyElementsOf(constraints);
        assertThat(database.indexes()).containsExactlyElementsOf(indexes);
        assertThat(database.rowCounts()).containsExactlyElementsOf(rows);
    }

    @Test
    void freshly017Database_isLeftAlone() {
        var database = PostgresTestDatabase.createWith("fixtures/schema-0.17.sql");
        database.execute("""
                INSERT INTO credential_definitions (id, participant_context_id, credential_type, validity, format, created_date, additional_context)
                VALUES ('definition-1', 'participant-1', 'MembershipCredential', 3600, 'VC1_0_JWT', 1, '["https://example.org/ctx"]');
                """);
        var columns = database.columns();

        migrate(database);

        assertThat(database.columns()).containsExactlyElementsOf(columns);
        assertThat(database.query("SELECT additional_context::text FROM credential_definitions"))
                .containsExactly("[\"https://example.org/ctx\"]");
    }

    @Test
    void didDocuments_pointToThePlainParticipantContextId_insteadOfTheEncodedOne() {
        var database = PostgresTestDatabase.createWith("fixtures/schema-0.16.sql");
        // 'YT8_Pj4' is base64url of "a??>>": both characters that differ between base64 and base64url, plus padding.
        database.execute(DID_INSERT.formatted("did:web:one", endpoints("ZGlkOndlYjpvbmU"), "did:web:one"));
        database.execute(DID_INSERT.formatted("did:web:two", endpoints("YT8_Pj4"), "a??>>"));
        database.execute(DID_INSERT.formatted("did:web:three", "{\"service\":[]}", "did:web:three"));
        database.execute("""
                INSERT INTO did_resources (did, create_timestamp, state_timestamp, state, did_document, participant_context_id)
                VALUES ('did:web:four', 1, 1, 300, '%s', NULL);
                """.formatted(endpoints("ZGlkOndlYjpvbmU")));

        migrate(database);

        assertThat(database.query("SELECT did || '|' || COALESCE(did_document::jsonb -> 'service' -> 0 ->> 'serviceEndpoint', 'none') FROM did_resources ORDER BY did"))
                .containsExactly(
                        "did:web:four|http://host/ih/credentials/v1/participants/ZGlkOndlYjpvbmU",
                        "did:web:one|http://host/ih/credentials/v1/participants/did:web:one",
                        "did:web:three|none",
                        "did:web:two|http://host/ih/credentials/v1/participants/a??>>");
        assertThat(database.query("SELECT (did_document::jsonb -> 'service' -> 1 ->> 'serviceEndpoint') FROM did_resources WHERE did = 'did:web:one'"))
                .containsExactly("http://host/is/issuance/v1alpha/participants/did:web:one");
    }

    @Test
    void didDocumentsOfLongParticipantContextIds_areRewrittenAcrossTheBase64LineBreaks() {
        var database = PostgresTestDatabase.createWith("fixtures/schema-0.16.sql");
        // PostgreSQL's encode(..., 'base64') breaks its output every 76 characters, i.e. every 57 bytes of input:
        // a DID this long (real participant ids are DIDs) is encoded over several lines.
        var shortId = "did:web:apim.dev.dataspace.eona-x.org:eonax:ih:did";
        var longId = "did:web:apim.prd.dataspace.eona-x.org:aeroportmarseilleprovence:identityhub:participant:did";
        var veryLongId = "did:web:apim.prd.dataspace.eona-x.org:" + "x".repeat(140) + ":ih:did";
        database.execute(DID_INSERT.formatted(shortId, endpoints(base64Url(shortId)), shortId));
        database.execute(DID_INSERT.formatted(longId, endpoints(base64Url(longId)), longId));
        database.execute(DID_INSERT.formatted(veryLongId, endpoints(base64Url(veryLongId)), veryLongId));
        assertThat(longId.getBytes(StandardCharsets.UTF_8).length).isGreaterThan(57);

        migrate(database);

        assertThat(database.query("SELECT did_document::jsonb -> 'service' -> 0 ->> 'serviceEndpoint' FROM did_resources ORDER BY length(did)"))
                .containsExactly(
                        "http://host/ih/credentials/v1/participants/" + shortId,
                        "http://host/ih/credentials/v1/participants/" + longId,
                        "http://host/ih/credentials/v1/participants/" + veryLongId);
    }

    @Test
    void didDocumentsAlreadyOnThePlainId_areLeftAlone() {
        var database = PostgresTestDatabase.createWith("fixtures/schema-0.17.sql");
        database.execute(DID_INSERT.formatted("did:web:one", endpoints("did:web:one"), "did:web:one"));

        migrate(database);
        migrate(database);

        assertThat(database.query("SELECT did_document::jsonb -> 'service' -> 0 ->> 'serviceEndpoint' FROM did_resources"))
                .containsExactly("http://host/ih/credentials/v1/participants/did:web:one");
    }

    @Test
    void runtimeWithoutDidResources_migratesWithoutFailing() {
        var database = PostgresTestDatabase.createWith("fixtures/schema-0.16.sql");
        database.execute("DROP TABLE did_resources");

        migrate(database);

        assertThat(database.query("SELECT COALESCE(to_regclass('did_resources')::text, 'absent')")).containsExactly("absent");
    }

    private static String endpoints(String id) {
        return """
                {"service":[{"type":"CredentialService","serviceEndpoint":"http://host/ih/credentials/v1/participants/%1$s"},\
                {"type":"IssuerService","serviceEndpoint":"http://host/is/issuance/v1alpha/participants/%1$s"}]}""".formatted(id);
    }

    private static String base64Url(String id) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(id.getBytes(StandardCharsets.UTF_8));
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
        assertThat(scripts).describedAs("the 0.17 migration scripts").hasSize(5);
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
