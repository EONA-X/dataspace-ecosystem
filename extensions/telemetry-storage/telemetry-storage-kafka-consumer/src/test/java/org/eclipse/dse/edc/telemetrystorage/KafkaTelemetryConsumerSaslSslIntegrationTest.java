package org.eclipse.dse.edc.telemetrystorage;

import org.apache.kafka.clients.CommonClientConfigs;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.config.SaslConfigs;
import org.apache.kafka.common.config.SslConfigs;
import org.apache.kafka.common.serialization.StringSerializer;
import org.eclipse.dse.edc.spi.telemetryagent.TelemetryRecord;
import org.eclipse.dse.edc.telemetry.testutil.KafkaSslTestFixtures;
import org.eclipse.dse.edc.telemetry.testutil.KafkaTestUtils;
import org.eclipse.dse.spi.telemetrystorage.TelemetryEventStore;
import org.eclipse.edc.json.JacksonTypeManager;
import org.eclipse.edc.spi.monitor.Monitor;
import org.eclipse.edc.spi.result.StoreResult;
import org.eclipse.edc.spi.types.TypeManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.KafkaContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.time.Duration;
import java.util.Properties;
import java.util.UUID;

import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Covers ticket #505 ("telemetry_kafka_ingestion_sasl_ssl") on the consumer side: a Kafka consumer
 * built by {@link KafkaTelemetryConsumerExtension} when configured with
 * {@code security.protocol=SASL_SSL}, {@code sasl.mechanism=PLAIN} and a PEM (default) or
 * password-protected JKS SSL truststore must connect over TLS, poll a
 * {@link TelemetryRecord} published on the encrypted channel, map it via
 * {@code TelemetryEventMapper}, and persist it via {@link TelemetryEventStore#save}.
 *
 * <p>There is no {@code GET /telemetry-events} endpoint in {@code TelemetryStorageApiController} (it
 * only exposes {@code POST}), so — consistent with the existing plaintext integration test for this
 * extension — the ticket's final "list and verify" step is proven by asserting what was captured by
 * the (mocked) {@link TelemetryEventStore#save} call instead of an HTTP round trip.
 */
@ExtendWith(MockitoExtension.class)
@Testcontainers
class KafkaTelemetryConsumerSaslSslIntegrationTest {

    private static final String SASL_USER = "telemetry-storage";
    private static final String SASL_PASSWORD = "secret-storage";
    private static final String STORE_PASSWORD = "changeit";

    private static final KafkaSslTestFixtures.SslMaterial SSL_MATERIAL;

    static {
        try {
            String dockerHost = DockerClientFactory.instance().dockerHostIpAddress();
            SSL_MATERIAL = KafkaSslTestFixtures.generate(
                    Files.createTempDirectory("kafka-ssl-consumer-it"), STORE_PASSWORD, dockerHost);
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    @Container
    private static final KafkaContainer KAFKA = KafkaSslTestFixtures.configureSaslSslBroker(
            new KafkaContainer(DockerImageName.parse("confluentinc/cp-kafka:7.6.0")),
            SSL_MATERIAL, SASL_USER, SASL_PASSWORD);

    private String topic;

    @Mock
    private TelemetryEventStore store;

    @Mock
    private Monitor monitor;

    private final TypeManager typeManager = new JacksonTypeManager();

    private KafkaTelemetryConsumerExtension kafkaTelemetryConsumerExtension;
    private KafkaProducer<String, String> producer;

    @BeforeEach
    void setUp() throws Exception {
        kafkaTelemetryConsumerExtension = new KafkaTelemetryConsumerExtension();
        injectFields();
        producer = new KafkaProducer<>(buildSaslSslProducerProperties());
    }

    @AfterEach
    void tearDown() {
        if (kafkaTelemetryConsumerExtension != null) {
            kafkaTelemetryConsumerExtension.shutdown();
        }
        if (producer != null) {
            producer.close();
        }
    }

    @Test
    void shouldConsumeAndPersistRecordWhenConfiguredWithSaslSslAndPemTruststore() throws Exception {
        assertRecordConsumedAndPersisted();
    }

    @Test
    void shouldConsumeAndPersistRecordWhenConfiguredWithSaslSslAndPasswordProtectedJksTruststore() throws Exception {
        setField("sslTruststoreLocation", SSL_MATERIAL.truststoreJksPath().toString());
        setField("sslTruststoreType", "JKS");
        setField("sslTruststorePassword", STORE_PASSWORD);

        assertRecordConsumedAndPersisted();
    }

    private void assertRecordConsumedAndPersisted() throws Exception {
        when(store.save(any())).thenReturn(StoreResult.success());

        startAndAwaitConsumer();

        TelemetryRecord record = KafkaTestUtils.buildTelemetryRecord(
                "testContract11", "did:web:provider.example.com", "tel-record-ssl-001", 200, 1024);
        sendRecord(record);

        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> {
            verify(store, atLeastOnce()).save(argThat(event ->
                    "tel-record-ssl-001".equals(event.id()) &&
                            "testContract11".equals(event.contractId()) &&
                            "did:web:provider.example.com".equals(event.participantId()) &&
                            event.responseStatusCode() == 200 &&
                            event.responseSize() == 1024));
            verify(monitor, atLeastOnce()).debug(contains("Persisted telemetry event"));
        });
    }

    private void injectFields() throws Exception {
        topic = KafkaTestUtils.TOPIC + "-sasl-ssl-" + UUID.randomUUID();
        setField("store", store);
        setField("typeManager", typeManager);
        setField("monitor", monitor);
        setField("bootstrapServers", KAFKA.getBootstrapServers());
        setField("topic", topic);
        setField("groupId", "sasl-ssl-test-group-" + UUID.randomUUID());
        setField("securityProtocol", "SASL_SSL");
        setField("saslMechanism", "PLAIN");
        setField("saslUsername", SASL_USER);
        setField("saslPassword", SASL_PASSWORD);
        setField("sslTruststoreLocation", SSL_MATERIAL.truststorePemPath().toString());
        setField("sslTruststoreType", "PEM");
    }

    private void startAndAwaitConsumer() {
        kafkaTelemetryConsumerExtension.start();
        await().atMost(Duration.ofSeconds(10))
                .until(() -> kafkaTelemetryConsumerExtension.isRunning());
    }

    private void sendRecord(TelemetryRecord record) throws Exception {
        String json = typeManager.writeValueAsString(record);
        producer.send(new ProducerRecord<>(topic, record.getId(), json)).get();
    }

    private Properties buildSaslSslProducerProperties() {
        Properties props = new Properties();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers());
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        props.put(ProducerConfig.ACKS_CONFIG, "all");
        props.put(ProducerConfig.RETRIES_CONFIG, 3);

        props.put(CommonClientConfigs.SECURITY_PROTOCOL_CONFIG, "SASL_SSL");
        props.put(SaslConfigs.SASL_MECHANISM, "PLAIN");
        props.put(SaslConfigs.SASL_JAAS_CONFIG,
                "org.apache.kafka.common.security.plain.PlainLoginModule required " +
                        "username=\"" + SASL_USER + "\" password=\"" + SASL_PASSWORD + "\";");
        props.put(SslConfigs.SSL_TRUSTSTORE_LOCATION_CONFIG, SSL_MATERIAL.truststorePemPath().toString());
        props.put(SslConfigs.SSL_TRUSTSTORE_TYPE_CONFIG, "PEM");

        return props;
    }

    private void setField(String fieldName, Object value) throws Exception {
        Field field = kafkaTelemetryConsumerExtension.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(kafkaTelemetryConsumerExtension, value);
    }
}
