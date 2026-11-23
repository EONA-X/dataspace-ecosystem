package org.eclipse.dse.edc.telemetry;

import org.apache.kafka.clients.CommonClientConfigs;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.config.SaslConfigs;
import org.apache.kafka.common.config.SslConfigs;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.eclipse.dse.edc.spi.telemetryagent.TelemetryRecord;
import org.eclipse.dse.edc.spi.telemetryagent.TelemetryRecordPublisher;
import org.eclipse.dse.edc.spi.telemetryagent.TelemetryRecordPublisherFactory;
import org.eclipse.dse.edc.telemetry.testutil.KafkaSslTestFixtures;
import org.eclipse.dse.edc.telemetry.testutil.KafkaTestUtils;
import org.eclipse.edc.json.JacksonTypeManager;
import org.eclipse.edc.spi.monitor.Monitor;
import org.eclipse.edc.spi.system.ServiceExtensionContext;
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
import java.util.Collections;
import java.util.Properties;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * Covers ticket #505 ("telemetry_kafka_ingestion_sasl_ssl") on the publisher side: the Kafka
 * producer built by {@link KafkaTelemetryRecordPublisherExtension} when configured with
 * {@code security.protocol=SASL_SSL}, {@code sasl.mechanism=PLAIN} and an SSL truststore must
 * connect over TLS and successfully publish a {@link TelemetryRecord}.
 *
 * <p>The default truststore type is {@code PEM}; this test sets {@code JKS} explicitly to exercise a
 * password-protected truststore.
 */
@ExtendWith(MockitoExtension.class)
@Testcontainers
class KafkaTelemetryRecordPublisherSaslSslIntegrationTest {

    private static final String SASL_USER = "telemetry-agent";
    private static final String SASL_PASSWORD = "secret-agent";
    private static final String STORE_PASSWORD = "changeit";

    private static final KafkaSslTestFixtures.SslMaterial SSL_MATERIAL;

    static {
        try {
            String dockerHost = DockerClientFactory.instance().dockerHostIpAddress();
            SSL_MATERIAL = KafkaSslTestFixtures.generate(
                    Files.createTempDirectory("kafka-ssl-publisher-it"), STORE_PASSWORD, dockerHost);
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    @Container
    private static final KafkaContainer KAFKA = KafkaSslTestFixtures.configureSaslSslBroker(
            new KafkaContainer(DockerImageName.parse("confluentinc/cp-kafka:7.6.0")),
            SSL_MATERIAL, SASL_USER, SASL_PASSWORD);

    private final TypeManager typeManager = new JacksonTypeManager();

    @Mock
    private Monitor monitor;

    @Mock
    private ServiceExtensionContext context;

    private KafkaTelemetryRecordPublisherExtension extension;
    private KafkaConsumer<String, String> witnessConsumer;
    private String topic;

    @BeforeEach
    void setUp() throws Exception {
        topic = "sasl-ssl-publisher-topic-" + UUID.randomUUID();

        extension = new KafkaTelemetryRecordPublisherExtension();
        injectFields();

        witnessConsumer = new KafkaConsumer<>(buildWitnessConsumerProperties());
        witnessConsumer.subscribe(Collections.singletonList(topic));
    }

    @AfterEach
    void tearDown() {
        extension.shutdown();
        if (witnessConsumer != null) {
            witnessConsumer.close();
        }
    }

    @Test
    void shouldPublishOverTlsWhenConfiguredWithSaslSslAndJksTruststore() throws Exception {
        TelemetryRecordPublisherFactory factory = extension.telemetryRecordPublisherFactory(context);
        try (TelemetryRecordPublisher publisher = factory.createClient(null)) {
            TelemetryRecord record = KafkaTestUtils.buildTelemetryRecord(
                    "testContract11", "did:web:provider.example.com", "tel-record-ssl-001", 200, 1024);

            Boolean result = publisher.sendRecord(record);

            assertThat(result).isTrue();
            verify(monitor, never()).severe(anyString());

            // Polled on this same thread (not inside an Awaitility callback) because KafkaConsumer
            // is not thread-safe and this witnessConsumer was subscribed on the test thread.
            ConsumerRecord<String, String> received = pollUntilRecordReceived();

            assertThat(received.value()).contains("tel-record-ssl-001");
            assertThat(received.value()).contains("testContract11");
        }
    }

    private ConsumerRecord<String, String> pollUntilRecordReceived() {
        long deadline = System.currentTimeMillis() + Duration.ofSeconds(15).toMillis();
        while (System.currentTimeMillis() < deadline) {
            ConsumerRecords<String, String> polled = witnessConsumer.poll(Duration.ofMillis(500));
            if (!polled.isEmpty()) {
                return polled.iterator().next();
            }
        }
        throw new AssertionError("No record received on witness consumer within timeout");
    }

    private void injectFields() throws Exception {
        setField("bootstrapServers", KAFKA.getBootstrapServers());
        setField("topic", topic);
        setField("securityProtocol", "SASL_SSL");
        setField("saslMechanism", "PLAIN");
        setField("saslUsername", SASL_USER);
        setField("saslPassword", SASL_PASSWORD);
        setField("sslTruststoreLocation", SSL_MATERIAL.truststoreJksPath().toString());
        setField("sslTruststoreType", "JKS");
        setField("sslTruststorePassword", STORE_PASSWORD);
        setField("typeManager", typeManager);
        setField("monitor", monitor);
    }

    private Properties buildWitnessConsumerProperties() {
        Properties props = new Properties();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers());
        props.put(ConsumerConfig.GROUP_ID_CONFIG, "sasl-ssl-publisher-witness-" + UUID.randomUUID());
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, "false");
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");

        props.put(CommonClientConfigs.SECURITY_PROTOCOL_CONFIG, "SASL_SSL");
        props.put(SaslConfigs.SASL_MECHANISM, "PLAIN");
        props.put(SaslConfigs.SASL_JAAS_CONFIG,
                "org.apache.kafka.common.security.plain.PlainLoginModule required " +
                        "username=\"" + SASL_USER + "\" password=\"" + SASL_PASSWORD + "\";");
        props.put(SslConfigs.SSL_TRUSTSTORE_LOCATION_CONFIG, SSL_MATERIAL.truststoreJksPath().toString());
        props.put(SslConfigs.SSL_TRUSTSTORE_TYPE_CONFIG, "JKS");
        props.put(SslConfigs.SSL_TRUSTSTORE_PASSWORD_CONFIG, STORE_PASSWORD);

        return props;
    }

    private void setField(String fieldName, Object value) throws Exception {
        Field field = extension.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(extension, value);
    }
}
