package org.eclipse.dse.edc.telemetrystorage;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SslTruststoreTypeTest {

    @Test
    void fromString_shouldResolveType_ignoringCase() {
        assertThat(SslTruststoreType.fromString("PEM")).isEqualTo(SslTruststoreType.PEM);
        assertThat(SslTruststoreType.fromString("pem")).isEqualTo(SslTruststoreType.PEM);
        assertThat(SslTruststoreType.fromString("Pem")).isEqualTo(SslTruststoreType.PEM);
        assertThat(SslTruststoreType.fromString("jks")).isEqualTo(SslTruststoreType.JKS);
        assertThat(SslTruststoreType.fromString("Jks")).isEqualTo(SslTruststoreType.JKS);
        assertThat(SslTruststoreType.fromString("pkcs12")).isEqualTo(SslTruststoreType.PKCS12);
        assertThat(SslTruststoreType.fromString("Pkcs12")).isEqualTo(SslTruststoreType.PKCS12);
    }

    @Test
    void fromString_shouldFail_whenTypeIsUnsupported() {
        assertThatThrownBy(() -> SslTruststoreType.fromString("BCFKS"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unsupported Kafka SSL truststore type 'BCFKS'")
                .hasMessageContaining("[JKS, PKCS12, PEM]");
    }

    @Test
    void isPasswordAllowed_shouldBeFalseOnlyForPem() {
        assertThat(SslTruststoreType.JKS.isPasswordAllowed()).isTrue();
        assertThat(SslTruststoreType.PKCS12.isPasswordAllowed()).isTrue();
        assertThat(SslTruststoreType.PEM.isPasswordAllowed()).isFalse();
    }
}
