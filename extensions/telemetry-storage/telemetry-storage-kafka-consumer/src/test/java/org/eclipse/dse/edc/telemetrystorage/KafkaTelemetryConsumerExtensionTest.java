package org.eclipse.dse.edc.telemetrystorage;

import org.apache.kafka.common.KafkaException;
import org.apache.kafka.common.config.SslConfigs;
import org.eclipse.dse.edc.telemetry.testutil.KafkaSslTestFixtures;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit test (no broker, no Docker) for the truststore settings of {@link KafkaTelemetryConsumerExtension}.
 *
 * <p>The SASL_SSL integration test cannot prove on its own that
 * {@code dse.telemetrystorage.kafka.ssl.truststore.password} is applied: a real JKS truststore loads
 * its trusted certificates without a password. A wrong password, on the other hand, makes the
 * {@code KafkaConsumer} constructor fail while loading the truststore, but only if the password is
 * actually passed to Kafka.
 */
class KafkaTelemetryConsumerExtensionTest {

    private static final String STORE_PASSWORD = "changeit";

    @TempDir
    private Path tempDir;

    @Test
    void start_shouldFail_whenTruststorePasswordIsWrong() throws Exception {
        var material = KafkaSslTestFixtures.generate(tempDir, STORE_PASSWORD);
        var extension = new KafkaTelemetryConsumerExtension();
        setField(extension, "bootstrapServers", "localhost:9092");
        setField(extension, "topic", "telemetry");
        setField(extension, "groupId", "truststore-password-test");
        setField(extension, "securityProtocol", "SASL_SSL");
        setField(extension, "saslMechanism", "PLAIN");
        setField(extension, "saslUsername", "user");
        setField(extension, "saslPassword", "password");
        setField(extension, "sslTruststoreLocation", material.truststoreJksPath().toString());
        setField(extension, "sslTruststoreType", "JKS");
        setField(extension, "sslTruststorePassword", "wrong-" + STORE_PASSWORD);

        assertThatThrownBy(extension::start)
                .isInstanceOf(KafkaException.class)
                .hasStackTraceContaining("password was incorrect");
    }

    @Test
    void buildConsumerProperties_shouldIgnoreTruststorePassword_whenTruststoreTypeIsPem() throws Exception {
        var material = KafkaSslTestFixtures.generate(tempDir, STORE_PASSWORD);
        var extension = new KafkaTelemetryConsumerExtension();
        setField(extension, "bootstrapServers", "localhost:9092");
        setField(extension, "topic", "telemetry");
        setField(extension, "groupId", "truststore-pem-password-test");
        setField(extension, "securityProtocol", "SASL_SSL");
        setField(extension, "saslMechanism", "PLAIN");
        setField(extension, "saslUsername", "user");
        setField(extension, "saslPassword", "password");
        setField(extension, "sslTruststoreLocation", material.truststorePemPath().toString());
        setField(extension, "sslTruststoreType", "PEM");
        setField(extension, "sslTruststorePassword", STORE_PASSWORD);

        var properties = extension.buildConsumerProperties();

        assertThat(properties)
                .containsEntry(SslConfigs.SSL_TRUSTSTORE_TYPE_CONFIG, "PEM")
                .doesNotContainKey(SslConfigs.SSL_TRUSTSTORE_PASSWORD_CONFIG);
    }

    @Test
    void buildConsumerProperties_shouldIgnoreTruststorePassword_whenTruststoreTypeIsPemIgnoringCase() throws Exception {
        for (var type : new String[]{"pem", "Pem"}) {
            var extension = new KafkaTelemetryConsumerExtension();
            setField(extension, "bootstrapServers", "localhost:9092");
            setField(extension, "topic", "telemetry");
            setField(extension, "groupId", "truststore-pem-case-test");
            setField(extension, "securityProtocol", "SASL_SSL");
            setField(extension, "saslMechanism", "PLAIN");
            setField(extension, "saslUsername", "user");
            setField(extension, "saslPassword", "password");
            setField(extension, "sslTruststoreLocation", "/tmp/ca.crt");
            setField(extension, "sslTruststoreType", type);
            setField(extension, "sslTruststorePassword", STORE_PASSWORD);

            assertThat(extension.buildConsumerProperties())
                    .containsEntry(SslConfigs.SSL_TRUSTSTORE_TYPE_CONFIG, "PEM")
                    .doesNotContainKey(SslConfigs.SSL_TRUSTSTORE_PASSWORD_CONFIG);
        }
    }

    @Test
    void buildConsumerProperties_shouldApplyTruststorePassword_whenTruststoreTypeIsJks() throws Exception {
        var material = KafkaSslTestFixtures.generate(tempDir, STORE_PASSWORD);
        var extension = new KafkaTelemetryConsumerExtension();
        setField(extension, "bootstrapServers", "localhost:9092");
        setField(extension, "topic", "telemetry");
        setField(extension, "groupId", "truststore-jks-password-test");
        setField(extension, "securityProtocol", "SASL_SSL");
        setField(extension, "saslMechanism", "PLAIN");
        setField(extension, "saslUsername", "user");
        setField(extension, "saslPassword", "password");
        setField(extension, "sslTruststoreLocation", material.truststoreJksPath().toString());
        setField(extension, "sslTruststoreType", "jks");
        setField(extension, "sslTruststorePassword", STORE_PASSWORD);

        var properties = extension.buildConsumerProperties();

        assertThat(properties)
                .containsEntry(SslConfigs.SSL_TRUSTSTORE_TYPE_CONFIG, "JKS")
                .containsEntry(SslConfigs.SSL_TRUSTSTORE_PASSWORD_CONFIG, STORE_PASSWORD);
    }

    @Test
    void buildConsumerProperties_shouldFail_whenTruststoreTypeIsUnsupported() throws Exception {
        var extension = new KafkaTelemetryConsumerExtension();
        setField(extension, "bootstrapServers", "localhost:9092");
        setField(extension, "topic", "telemetry");
        setField(extension, "groupId", "truststore-unsupported-type-test");
        setField(extension, "securityProtocol", "SASL_SSL");
        setField(extension, "saslMechanism", "PLAIN");
        setField(extension, "sslTruststoreLocation", "/tmp/truststore");
        setField(extension, "sslTruststoreType", "BCFKS");

        assertThatThrownBy(extension::buildConsumerProperties)
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unsupported Kafka SSL truststore type 'BCFKS'");
    }

    private static void setField(Object target, String fieldName, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(target, value);
    }
}
