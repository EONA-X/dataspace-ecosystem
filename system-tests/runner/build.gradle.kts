plugins {
    `java-library`
    `java-test-fixtures`
}

// Configure test task to pass system properties
tasks.test {
    // Not excluded by integration-tests.gradle's EndToEndTest(s) filename pattern (that init
    // script never applies here) -- excluded directly so a known-limitation-tagged test
    // (e.g. #971) doesn't fail test:e2e while the underlying gap is still open.
    useJUnitPlatform {
        excludeTags("known-limitation")
    }
    // Pass all system properties that start with "cluster.", "kubectl.", "developer.", or "ssh."
    // to the test JVM.
    System.getProperties().forEach { key, value ->
        if (key.toString().startsWith("cluster.") || key.toString().startsWith("kubectl.") ||
            key.toString().startsWith("developer.") || key.toString().startsWith("ssh.")) {
            systemProperty(key.toString(), value.toString())
        }
    }
    // cluster.hostsFile (CI only): a plain hosts(5)-format file resolving cluster.hostname to its
    // IP without the JVM having to hit the network's own DNS -- the CI runner has no local
    // override for nip.io's public resolution, unlike the in-cluster CoreDNS override that exists
    // for the same reason (see bootstrap-k3s-v3.sh). jdk.net.hosts.file is the JDK's own hook for
    // this, read once at InetAddress's static init.
    System.getProperty("cluster.hostsFile")?.let { systemProperty("jdk.net.hosts.file", it) }
}

dependencies {
    testImplementation(libs.edc.spi.identity.did)
    testImplementation(libs.awaitility)
    testImplementation(libs.edc.spi.dpf)
    testImplementation(libs.edc.spi.vc)
    testImplementation(libs.jakarta.rsApi)
    testImplementation(libs.edc.lib.keys)
    testImplementation(project(":spi:telemetry-service-spi"))
    testImplementation(project(":extensions:common:policies"))
    testImplementation(project(":spi:common-spi"))
    testImplementation(libs.jjwt.api)
    testImplementation(libs.jjwt.impl)
    testImplementation(libs.jjwt.jackson)

    testImplementation(libs.postgres)

    testFixturesApi(libs.restAssured)
    testFixturesApi(testFixtures(libs.edc.ext.api.management.test.fixtures))

    testFixturesImplementation(project(":spi:common-spi"))
    testFixturesImplementation(project(":extensions:common:policies"))
    testFixturesImplementation(project(":extensions:issuer-service:domain-attestation-api"))
    testFixturesImplementation(project(":extensions:issuer-service:membership-attestation-api"))
    testFixturesImplementation(libs.edc.issuerservice.api.credentialdefinition)
    testFixturesImplementation(libs.edc.issuerservice.api.attestation)
    testFixturesImplementation(libs.edc.issuerservice.api.holder)
    testFixturesImplementation(libs.edc.identityhub.api.verifiablecredentials)
    testFixturesImplementation(libs.edc.spi.vc)
    testFixturesImplementation(libs.edc.lib.crypto.common)
    testFixturesImplementation(libs.edc.core.token)
    testFixturesImplementation(libs.edc.lib.token)
    testFixturesImplementation(libs.edc.spi.jsonld)
    testFixturesImplementation(libs.edc.federatedcatalog.spi.core)
    testFixturesImplementation(libs.edc.identityhub.spi.core)
    testFixturesImplementation(libs.edc.spi.identity.did)
    testFixturesImplementation(libs.awaitility)
    testImplementation(libs.edc.core.junit)
    testImplementation(libs.mockito.junit.jupiter)
    testImplementation(libs.junit.jupiter.api)
    testImplementation(libs.junit.jupiter.params)
    testImplementation(libs.testcontainers.junit.jupiter)
    testRuntimeOnly(libs.junit.jupiter.engine)
    testImplementation(libs.assertj)
    testImplementation(libs.kafka.clients)
    testFixturesImplementation(libs.kafka.clients)

}
