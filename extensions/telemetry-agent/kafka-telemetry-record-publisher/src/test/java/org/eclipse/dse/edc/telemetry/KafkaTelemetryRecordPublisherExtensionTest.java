package org.eclipse.dse.edc.telemetry;

import org.apache.kafka.common.config.SslConfigs;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit test (no broker, no Docker) for the truststore settings of {@link KafkaTelemetryRecordPublisherExtension}.
 */
class KafkaTelemetryRecordPublisherExtensionTest {

    private static final String STORE_PASSWORD = "changeit";

    @Test
    void buildProducerProperties_shouldIgnoreTruststorePassword_whenTruststoreTypeIsPem() throws Exception {
        for (var type : new String[]{"PEM", "pem", "Pem"}) {
            var properties = extension("SASL_SSL", type, STORE_PASSWORD).buildProducerProperties();

            assertThat(properties)
                    .containsEntry(SslConfigs.SSL_TRUSTSTORE_TYPE_CONFIG, "PEM")
                    .doesNotContainKey(SslConfigs.SSL_TRUSTSTORE_PASSWORD_CONFIG);
        }
    }

    @Test
    void buildProducerProperties_shouldApplyTruststorePassword_whenTruststoreTypeAllowsIt() throws Exception {
        assertThat(extension("SASL_SSL", "JKS", STORE_PASSWORD).buildProducerProperties())
                .containsEntry(SslConfigs.SSL_TRUSTSTORE_TYPE_CONFIG, "JKS")
                .containsEntry(SslConfigs.SSL_TRUSTSTORE_PASSWORD_CONFIG, STORE_PASSWORD);
        assertThat(extension("SASL_SSL", "pkcs12", STORE_PASSWORD).buildProducerProperties())
                .containsEntry(SslConfigs.SSL_TRUSTSTORE_TYPE_CONFIG, "PKCS12")
                .containsEntry(SslConfigs.SSL_TRUSTSTORE_PASSWORD_CONFIG, STORE_PASSWORD);
    }

    @Test
    void buildProducerProperties_shouldApplySsl_whenSecurityProtocolIsSaslSslIgnoringCase() throws Exception {
        var properties = extension("sasl_ssl", "jks", STORE_PASSWORD).buildProducerProperties();

        assertThat(properties).containsKey(SslConfigs.SSL_TRUSTSTORE_TYPE_CONFIG);
    }

    @Test
    void buildProducerProperties_shouldNotApplySsl_whenSecurityProtocolIsSaslPlaintext() throws Exception {
        var properties = extension("SASL_PLAINTEXT", "BCFKS", STORE_PASSWORD).buildProducerProperties();

        assertThat(properties)
                .doesNotContainKey(SslConfigs.SSL_TRUSTSTORE_TYPE_CONFIG)
                .doesNotContainKey(SslConfigs.SSL_TRUSTSTORE_PASSWORD_CONFIG);
    }

    @Test
    void buildProducerProperties_shouldFail_whenTruststoreTypeIsUnsupportedWithSaslSsl() throws Exception {
        var extension = extension("SASL_SSL", "BCFKS", STORE_PASSWORD);

        assertThatThrownBy(extension::buildProducerProperties)
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unsupported Kafka SSL truststore type 'BCFKS'");
    }

    private static KafkaTelemetryRecordPublisherExtension extension(
            String securityProtocol, String truststoreType, String truststorePassword) throws Exception {
        var extension = new KafkaTelemetryRecordPublisherExtension();
        setField(extension, "bootstrapServers", "localhost:9092");
        setField(extension, "securityProtocol", securityProtocol);
        setField(extension, "saslMechanism", "PLAIN");
        setField(extension, "saslUsername", "user");
        setField(extension, "saslPassword", "password");
        setField(extension, "sslTruststoreLocation", "/tmp/truststore");
        setField(extension, "sslTruststoreType", truststoreType);
        setField(extension, "sslTruststorePassword", truststorePassword);
        return extension;
    }

    private static void setField(Object target, String fieldName, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(target, value);
    }
}
