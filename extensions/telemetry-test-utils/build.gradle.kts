plugins {
    `java-library`
}

dependencies {
    api(libs.kafka.clients)
    api(libs.testcontainers.kafka)
    api(project(":spi:telemetry-agent-spi"))

    testImplementation(libs.edc.core.junit)
    testImplementation(libs.assertj)
}
