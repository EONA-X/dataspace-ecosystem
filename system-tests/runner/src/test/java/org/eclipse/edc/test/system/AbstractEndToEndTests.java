package org.eclipse.edc.test.system;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.json.JsonArray;
import jakarta.json.JsonObject;
import jakarta.json.JsonValue;
import org.eclipse.edc.identityhub.spi.verifiablecredentials.model.VcStatus;
import org.eclipse.edc.jsonld.TitaniumJsonLd;
import org.eclipse.edc.jsonld.spi.JsonLd;
import org.eclipse.edc.jsonld.util.JacksonJsonLd;
import org.eclipse.edc.spi.monitor.ConsoleMonitor;
import org.eclipse.edc.spi.monitor.Monitor;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.eclipse.dse.iam.policy.PolicyConstants.DOMAIN_CREDENTIAL_TYPE;
import static org.eclipse.dse.iam.policy.PolicyConstants.MEMBERSHIP_CREDENTIAL_TYPE;
import static org.eclipse.edc.connector.controlplane.transfer.spi.types.TransferProcessStates.STARTED;
import static org.eclipse.edc.jsonld.spi.JsonLdKeywords.ID;
import static org.eclipse.edc.jsonld.spi.PropertyAndTypeNames.DCAT_DATASET_ATTRIBUTE;
import static org.eclipse.edc.test.system.TestConstants.DEFAULT_TIMEOUT;

public abstract class AbstractEndToEndTests {

    protected static final ObjectMapper MAPPER = JacksonJsonLd.createObjectMapper();
    protected static final Duration TEST_TIMEOUT = DEFAULT_TIMEOUT;
    protected static final Duration CREDENTIAL_ISSUANCE_TIMEOUT = Duration.ofSeconds(60);
    protected static final Monitor MONITOR = new ConsoleMonitor();
    private static final JsonLd JSON_LD = new TitaniumJsonLd(MONITOR);
    private static final Duration TEST_POLL_INTERVAL = Duration.ofMillis(500);
    public static final String HTTP_DATA_PULL = "HttpData-PULL";
    // The federated-catalog crawler (federated-catalog-core-2025, the only module that
    // registers a working crawler in 0.15.0) serializes Catalog#participantId under the
    // DSP 2025/1 namespace, not DSPACE_SCHEMA (still v0.8 upstream, see Namespaces.java) --
    // confirmed live on lourmel-e2e.
    private static final String DSPACE_SCHEMA_2025_1 = "https://w3id.org/dspace/2025/1/";

    protected static final List<String> PARTICIPANT_NAMES = List.of("authority", "provider", "consumer");
    protected static final List<String> ASSET_OWNING_PARTICIPANTS = List.of("provider", "consumer");

    // Tables the standard EDC control-plane/data-plane schema creates during the suite's own
    // @Test methods, for provider/consumer (ASSET_OWNING_PARTICIPANTS) only — authority has no
    // data-plane module and never negotiates/transfers, so these stay empty for it. Shared between
    // LocalEndToEndTests and HeaderSecretFunctionalTest: both create provider assets/policies/
    // contract-defs and need the same replay-safety, but as separate JUnit classes with their own
    // independent @BeforeAll. Never includes edc_holder_credentialrequest, participant_context, or
    // edc_lease.
    protected static final List<String> EDC_TABLES = List.of(
            "edc_asset", "edc_policydefinitions", "edc_contract_definitions",
            "edc_contract_negotiation", "edc_contract_agreement", "edc_transfer_process",
            "edc_policy_monitor", "edc_edr_entry", "edc_accesstokendata", "edc_agreement_retirement",
            "edc_data_plane");

    // authority also runs the issuer-service and telemetry-storage schemas on top of the standard
    // EDC_TABLES above. Only LocalEndToEndTests exercises these — HeaderSecretFunctionalTest never
    // touches authority at all, so it only ever resets 'provider' against EDC_TABLES.
    protected static final List<String> AUTHORITY_ISSUER_TABLES = List.of(
            "attestation_definitions", "credential_definitions", "holders",
            "membership_attestation", "domain_attestation", "edc_issuance_process");

    protected static final List<String> AUTHORITY_TELEMETRY_TABLES = List.of("telemetry_event", "report");

    // Targeted by DatabaseCleaner with a scoped DELETE instead of a blanket TRUNCATE (purgeStaleEntries()
    // for the first four, the DomainCredential-only slice of credential_resource for the fifth) — see
    // DatabaseCleaner for why each one needs that narrower treatment instead of living in EDC_TABLES.
    protected static final List<String> PURGE_ONLY_TABLES = List.of(
            "edc_holder_credentialrequest", "edc_credential_offers", "edc_lease", "edc_jti_validation",
            "credential_resource");

    // Filled once at pod boot by the service itself, never by test traffic. participant_context/
    // keypair_resource/did_resources: ParticipantContextSeedExtension + ParticipantContextEventCoordinator
    // (identity-hub) create the pod's own identity on startup. edc_data_plane_instance: self-registered by
    // DataplaneSelfRegistrationExtension under a stable componentId, never duplicates. Truncating any of
    // these kills the participant's live identity or de-registers its data-plane, so none of this suite's
    // resets ever touch them.
    protected static final List<String> BOOT_POPULATED_TABLES = List.of(
            "participant_context", "keypair_resource", "did_resources", "edc_data_plane_instance");

    // Flyway's own migration bookkeeping (FlywayMigrationExtension.prepare(), one row set per module per
    // boot). Flyway already guards it with cleanDisabled(true); listed here only so checkNoUnknownTables()
    // below doesn't flag it as unaccounted for.
    protected static final List<String> FLYWAY_BOOKKEEPING_TABLES = List.of("flyway_schema_history");

    // Never populated by any live dse code path — only ever filled manually via
    // infrastructure/scripts/lourmel/init-dataspace-playground.sh's seed_participant_ids(). Nothing for
    // this suite to clean; listed here only so checkNoUnknownTables() below doesn't flag it.
    protected static final List<String> MANUAL_SEED_ONLY_TABLES = List.of("participant_id");

    private static final int CREDENTIAL_REQUEST_MAX_ATTEMPTS = 5;
    private static final int VC_STATUS_ISSUED = VcStatus.ISSUED.code();

    // Every table this suite knows about, across all the lists above -- computed once since none
    // of those lists change at runtime. Used by checkNoUnknownTables() below.
    private static final Set<String> KNOWN_TABLES = Stream.of(EDC_TABLES, AUTHORITY_ISSUER_TABLES,
            AUTHORITY_TELEMETRY_TABLES, PURGE_ONLY_TABLES, BOOT_POPULATED_TABLES,
            FLYWAY_BOOKKEEPING_TABLES, MANUAL_SEED_ONLY_TABLES)
            .flatMap(List::stream)
            .collect(Collectors.toSet());

    /**
     * Verifies a participant's DB is in the state a previous run's own cleanup should have left it
     * in (empty of EDC_TABLES), and only forces a reset if it isn't — the nominal case is a
     * no-op check.
     */
    protected static void resetParticipant(String participant, List<String> tables) {
        if (!DatabaseCleaner.isEmpty(participant, tables)) {
            MONITOR.warning("DB not empty for '" + participant + "' at startup — the previous run probably didn't finish its cleanup. Forcing a reset before continuing.");
            DatabaseCleaner.truncateTables(participant, tables);
        }
    }

    /**
     * resetParticipant() against the standard EDC_TABLES — what any plain participant (provider,
     * consumer) needs. authority needs its extra table sets reset too, see resetAllParticipants().
     */
    protected static void resetParticipant(String participant) {
        resetParticipant(participant, EDC_TABLES);
        checkNoUnknownTables(participant);
    }

    /**
     * Full 3-participant reset (authority + provider + consumer), for @EndToEndTest classes that
     * exercise the whole dataspace rather than just 'provider' in isolation. Today only
     * LocalEndToEndTests needs this — HeaderSecretFunctionalTest calls resetParticipant("provider")
     * directly instead, since it never touches authority or consumer.
     */
    protected static void resetAllParticipants() {
        for (String participant : ASSET_OWNING_PARTICIPANTS) {
            resetParticipant(participant);
        }
        resetParticipant("authority", AUTHORITY_ISSUER_TABLES);
        resetParticipant("authority", AUTHORITY_TELEMETRY_TABLES);
        checkNoUnknownTables("authority");
        for (String participant : PARTICIPANT_NAMES) {
            DatabaseCleaner.purgeStaleEntries(participant);
        }
    }

    /**
     * Drift check: compares the participant's real Postgres schema (pg_tables) against every table
     * list this suite knows about. A table present in the DB but in none of these lists means a
     * feature added a table nobody has classified yet — it could be silently accumulating rows no
     * run ever cleans, the exact bug class dse!144/eona-x/backlog#1077 started from. Warns rather
     * than fails: an unclassified table is a signal to go add it to the right list above, not
     * necessarily a broken run.
     */
    private static void checkNoUnknownTables(String participant) {
        var unknown = DatabaseCleaner.listTables(participant).stream()
                .filter(table -> !KNOWN_TABLES.contains(table))
                .toList();
        if (!unknown.isEmpty()) {
            MONITOR.warning("Unclassified table(s) found in '" + participant + "': " + unknown +
                    " — not in any known purge/preserve list in AbstractEndToEndTests (see eona-x/backlog#1077). " +
                    "Add it to the right list before trusting this run's DB-reset coverage.");
        }
    }

    protected List<JsonObject> queryParticipantDatasets(AbstractAuthority authority, String participantDid, String catalogUrl) {
        AtomicReference<List<JsonObject>> datasets = new AtomicReference<>();
        await().atMost(TEST_TIMEOUT)
                .pollInterval(TEST_POLL_INTERVAL)
                .untilAsserted(() -> {
                    var catalog = authority.queryCatalog(MAPPER, JSON_LD, catalogUrl).stream()
                            .filter(isCatalogOf(participantDid))
                            .findFirst()
                            .orElseThrow(() -> new AssertionError("Failed to find Catalog for participant %s".formatted(participantDid)));
                    datasets.set(Optional.ofNullable(catalog.getJsonArray(DCAT_DATASET_ATTRIBUTE)).map(arr -> arr.stream().map(JsonValue::asJsonObject).toList()).orElse(List.of()));
                });

        return datasets.get();
    }

    protected String negotiationContractAndStartTransfer(AbstractParticipant consumer, AbstractParticipant provider, String assetId) {
        return negotiationContractAndStartTransfer(consumer, provider, assetId, HTTP_DATA_PULL);
    }

    protected String negotiationContractAndStartTransfer(AbstractParticipant consumer, AbstractParticipant provider, String assetId, String transferType) {
        var transferProcessId = consumer.participantClient().requestAssetFrom(assetId, provider.participantClient())
                .withTransferType(transferType)
                .execute();

        await().atMost(TEST_TIMEOUT).untilAsserted(() -> {
            var state = consumer.participantClient().getTransferProcessState(transferProcessId);
            assertThat(state).isEqualTo(STARTED.name());
        });

        return transferProcessId;
    }

    /**
     * Waits for a single credential type to reach the holder. Issuance goes through a lease on
     * the same DB row from both the holder's own request-send state machine and the issuer's
     * delivery callback (org.eclipse.edc.sql.lease.SqlLeaseContext, upstream IdentityHub/Connector) —
     * firing every credential request for every participant up front, then checking them all
     * afterward, lets several of these leases contend at once and reliably stalls at CREATED.
     * Requesting one credential at a time and waiting for THIS ONE to land before moving on
     * (mirroring infrastructure/scripts/lourmel/init-dataspace-playground.sh's step5, which does
     * the same thing one participant at a time) avoids that contention.
     */
    protected static void waitForCredentialType(AbstractEntity participant, String credentialType) {
        await().atMost(CREDENTIAL_ISSUANCE_TIMEOUT).untilAsserted(() -> {
            boolean hasType = false;
            List<JsonObject> verifiableCredentials = participant.getCredentials(MAPPER, credentialType);
            for (JsonObject verifiableCredential : verifiableCredentials) {
                JsonObject vc = verifiableCredential.getJsonObject("verifiableCredential");
                JsonObject credential = vc.getJsonObject("credential");
                JsonArray types = credential.getJsonArray("type");
                for (int j = 0; j < types.size(); j++) {
                    if (types.getString(j).equals(credentialType)) {
                        hasType = true;
                    }
                }
            }
            assert hasType : "Missing " + credentialType + " type";
        });
    }

    /**
     * Onboards a participant against {@code authority} (holder + membership/domain attestations)
     * and requests both MembershipCredential and DomainCredential, idempotently — skips issuance
     * for any credential type the participant already holds in ISSUED state. Safe to call on
     * every run regardless of prior state, so a test class's own @BeforeAll can self-bootstrap
     * instead of depending on an externally, manually pre-onboarded dataspace.
     */
    protected static void initializeParticipant(AbstractAuthority authority, AbstractEntity participant) {
        authority.createParticipant(participant.name(), participant.did());
        requestAndWaitForCredential(authority, participant, MEMBERSHIP_CREDENTIAL_TYPE, "membership-credential-def-1");
        requestAndWaitForCredential(authority, participant, DOMAIN_CREDENTIAL_TYPE, "domain-credential-def-1");
    }

    private static boolean hasIssuedCredential(AbstractEntity participant, String credentialType) {
        try {
            return participant.getCredentials(MAPPER, credentialType).stream()
                    .anyMatch(vc -> vc.getInt("state") == VC_STATUS_ISSUED);
        } catch (Exception | AssertionError e) {
            return false;
        }
    }

    private static void requestAndWaitForCredential(AbstractAuthority authority, AbstractEntity participant, String credentialType, String credentialDefinitionId) {
        if (hasIssuedCredential(participant, credentialType)) {
            return;
        }
        participant.withRetry(CREDENTIAL_REQUEST_MAX_ATTEMPTS, () -> {
            participant.requestCredential(authority.did(), credentialType, credentialDefinitionId);
            waitForCredentialType(participant, credentialType);
        });
    }

    private static Predicate<JsonObject> isCatalogOf(String did) {
        return catalog -> catalog.getJsonArray(DSPACE_SCHEMA_2025_1 + "participantId")
                .stream()
                .allMatch(jsonValue -> did.equals(jsonValue.asJsonObject().getString(ID)));
    }


}
