plugins {
    `java-library`
}

dependencies {
    api(libs.edc.spi.core)
    api(libs.edc.spi.controlplane)

    testImplementation(libs.edc.core.junit)
    testImplementation(libs.edc.core.boot)
    testImplementation(libs.assertj)
    testImplementation(libs.junit.jupiter.api)
    testImplementation(libs.mockito.junit.jupiter)
}
