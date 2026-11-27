plugins {
    `java-library`
}

dependencies {
    implementation(libs.edc.spi.core)
    implementation(libs.edc.spi.protocol)

    testImplementation(libs.edc.core.junit)
}
