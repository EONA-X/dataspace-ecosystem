package org.eclipse.dse.edc.telemetry.testutil;

import org.testcontainers.containers.KafkaContainer;
import org.testcontainers.utility.MountableFile;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * Generates throwaway TLS key/trust material for SASL_SSL Kafka integration tests, via the JDK's
 * {@code keytool} binary (invoked through {@link ProcessBuilder}, no extra test dependency).
 *
 * <p>Produces, in a caller-supplied working directory:
 * <ul>
 *   <li>a broker keystore (JKS) holding a self-signed keypair for {@code CN=localhost}
 *       (SAN: {@code localhost}, {@code 127.0.0.1});</li>
 *   <li>a client truststore in <b>JKS</b> format containing the broker's certificate — usable
 *       with the publisher extension (which applies the truststore password);</li>
 *   <li>a client truststore in <b>PEM</b> format (the raw exported certificate) containing the same
 *       certificate — matching {@code KafkaTelemetryConsumerExtension}'s real default truststore
 *       type.</li>
 * </ul>
 *
 */
public final class KafkaSslTestFixtures {

    private static final String BROKER_KEYSTORE_FILENAME = "broker.keystore.jks";
    private static final String SECRETS_DIR = "/etc/kafka/secrets/";
    private static final String ALIAS = "broker";
    private static final String DNAME = "CN=localhost, OU=DSE Test, O=DSE, L=Test, ST=Test, C=FR";
    private static final Pattern IPV4_PATTERN = Pattern.compile("^\\d{1,3}(\\.\\d{1,3}){3}$");
    private static final int KEY_SIZE = 2048;
    private static final int VALIDITY_DAYS = 3650;
    private static final long KEYTOOL_TIMEOUT_SECONDS = 60;

    private KafkaSslTestFixtures() {
    }

    /**
     * Result carrier reused as-is by both the publisher and the consumer SASL_SSL integration
     * tests, so the certificate generation logic lives in a single place.
     */
    public record SslMaterial(
            Path brokerKeystorePath,
            Path truststoreJksPath,
            Path truststorePemPath,
            String storePassword
    ) {
    }

    /**
     * Generates a fresh self-signed broker keystore plus the matching JKS and PEM client
     * truststores inside {@code workingDir}.
     *
     * @param workingDir an existing, writable, empty directory (typically a freshly created
     *                    temporary directory) that will receive the generated files
     * @param storePassword the password used for the broker keystore and the JKS truststore
     *                      (the PEM truststore is never password-protected, PEM files have no
     *                      such notion for Kafka)
     * @param extraSanHosts additional hostnames/IPs to include as Subject Alternative Names, on
     *                      top of the always-included {@code localhost}/{@code 127.0.0.1} — callers
     *                      should pass the Testcontainers-resolved Docker host (e.g.
     *                      {@code DockerClientFactory.instance().dockerHostIpAddress()}) so the
     *                      certificate stays valid for TLS hostname verification even when the
     *                      broker is reached through a non-"localhost" Docker host in CI
     */
    public static SslMaterial generate(Path workingDir, String storePassword, String... extraSanHosts) {
        Path brokerKeystorePath = workingDir.resolve(BROKER_KEYSTORE_FILENAME);
        Path truststoreJksPath = workingDir.resolve("client.truststore.jks");
        Path truststorePemPath = workingDir.resolve("client.truststore.pem");

        runKeytool(
                "-genkeypair",
                "-keystore", brokerKeystorePath.toString(),
                "-storetype", "JKS",
                "-storepass", storePassword,
                "-keypass", storePassword,
                "-alias", ALIAS,
                "-keyalg", "RSA",
                "-keysize", String.valueOf(KEY_SIZE),
                "-validity", String.valueOf(VALIDITY_DAYS),
                "-dname", DNAME,
                "-ext", "SAN=" + buildSanExtension(extraSanHosts),
                "-noprompt"
        );

        runKeytool(
                "-exportcert",
                "-keystore", brokerKeystorePath.toString(),
                "-storepass", storePassword,
                "-alias", ALIAS,
                "-rfc",
                "-file", truststorePemPath.toString()
        );

        runKeytool(
                "-importcert",
                "-keystore", truststoreJksPath.toString(),
                "-storepass", storePassword,
                "-alias", ALIAS,
                "-file", truststorePemPath.toString(),
                "-noprompt"
        );

        return new SslMaterial(
                brokerKeystorePath,
                truststoreJksPath,
                truststorePemPath,
                storePassword
        );
    }

    /**
     * Configures a Confluent {@link KafkaContainer} so that its client-facing listener speaks
     * SASL_SSL (PLAIN) with the broker keystore from {@code material}. The listener is deliberately
     * kept under the name {@code PLAINTEXT}: {@link KafkaContainer} wires its advertised listeners
     * around that name, so only its protocol mapping is overridden here. Because the advertised
     * listener does not start with {@code SSL://}, the image's {@code *_FILENAME}/{@code *_CREDENTIALS}
     * shortcuts are skipped, hence the explicit keystore location and passwords.
     */
    public static KafkaContainer configureSaslSslBroker(KafkaContainer kafka, SslMaterial material,
                                                        String saslUser, String saslPassword) {
        return kafka
                .withEnv("KAFKA_LISTENER_SECURITY_PROTOCOL_MAP", "BROKER:PLAINTEXT,PLAINTEXT:SASL_SSL")
                .withEnv("KAFKA_SASL_ENABLED_MECHANISMS", "PLAIN")
                .withEnv("KAFKA_LISTENER_NAME_PLAINTEXT_SASL_ENABLED_MECHANISMS", "PLAIN")
                .withEnv("KAFKA_LISTENER_NAME_PLAINTEXT_PLAIN_SASL_JAAS_CONFIG",
                        "org.apache.kafka.common.security.plain.PlainLoginModule required " +
                                "username=\"" + saslUser + "\" password=\"" + saslPassword + "\" " +
                                "user_" + saslUser + "=\"" + saslPassword + "\";")
                .withEnv("KAFKA_SSL_KEYSTORE_LOCATION", SECRETS_DIR + BROKER_KEYSTORE_FILENAME)
                .withEnv("KAFKA_SSL_KEYSTORE_PASSWORD", material.storePassword())
                .withEnv("KAFKA_SSL_KEY_PASSWORD", material.storePassword())
                .withEnv("KAFKA_LISTENER_NAME_PLAINTEXT_SSL_CLIENT_AUTH", "none")
                .withCopyFileToContainer(MountableFile.forHostPath(material.brokerKeystorePath()),
                        SECRETS_DIR + BROKER_KEYSTORE_FILENAME);
    }

    private static String buildSanExtension(String... extraHosts) {
        Set<String> dnsNames = new LinkedHashSet<>();
        Set<String> ips = new LinkedHashSet<>();
        dnsNames.add("localhost");
        ips.add("127.0.0.1");

        if (extraHosts != null) {
            for (String host : extraHosts) {
                if (host == null || host.isBlank()) {
                    continue;
                }
                if (IPV4_PATTERN.matcher(host).matches()) {
                    ips.add(host);
                } else {
                    dnsNames.add(host);
                }
            }
        }

        StringBuilder san = new StringBuilder();
        dnsNames.forEach(dns -> appendSanEntry(san, "dns:" + dns));
        ips.forEach(ip -> appendSanEntry(san, "ip:" + ip));
        return san.toString();
    }

    private static void appendSanEntry(StringBuilder san, String entry) {
        if (san.length() > 0) {
            san.append(',');
        }
        san.append(entry);
    }

    private static void runKeytool(String... args) {
        List<String> command = new ArrayList<>();
        command.add("keytool");
        command.addAll(Arrays.asList(args));

        Process process;
        try {
            process = new ProcessBuilder(command).redirectErrorStream(true).start();
        } catch (IOException e) {
            throw new IllegalStateException(
                    "Could not start 'keytool' — a full JDK (not a JRE) with 'keytool' on PATH is required " +
                            "to generate SASL_SSL test fixtures. Command: " + command, e);
        }

        String output;
        try {
            output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read 'keytool' output for command: " + command, e);
        }

        boolean finished;
        try {
            finished = process.waitFor(KEYTOOL_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for 'keytool' command: " + command, e);
        }

        if (!finished) {
            process.destroyForcibly();
            throw new IllegalStateException("'keytool' command timed out after " + KEYTOOL_TIMEOUT_SECONDS +
                    "s: " + command + "\nOutput:\n" + output);
        }
        if (process.exitValue() != 0) {
            throw new IllegalStateException("'keytool' command failed (exit=" + process.exitValue() + "): " +
                    command + "\nOutput:\n" + output);
        }
    }
}
