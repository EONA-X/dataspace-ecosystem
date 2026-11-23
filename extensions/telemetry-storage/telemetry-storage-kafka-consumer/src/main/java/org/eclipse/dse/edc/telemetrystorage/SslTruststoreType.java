package org.eclipse.dse.edc.telemetrystorage;

import java.util.Arrays;
import java.util.Locale;

/**
 * Truststore types accepted by Kafka for {@code ssl.truststore.type}, with whether a
 * {@code ssl.truststore.password} may be supplied for that type.
 */
enum SslTruststoreType {

    JKS(true),
    PKCS12(true),
    /** Kafka rejects a truststore password for PEM ("SSL trust store password cannot be specified for PEM format"). */
    PEM(false);

    private final boolean passwordAllowed;

    SslTruststoreType(boolean passwordAllowed) {
        this.passwordAllowed = passwordAllowed;
    }

    boolean isPasswordAllowed() {
        return passwordAllowed;
    }

    /**
     * Case-insensitive lookup.
     *
     * @throws IllegalArgumentException if the value is not a supported truststore type
     */
    static SslTruststoreType fromString(String value) {
        try {
            return valueOf(value.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(
                    "Unsupported Kafka SSL truststore type '" + value + "', expected one of " + Arrays.toString(values()), e);
        }
    }
}
