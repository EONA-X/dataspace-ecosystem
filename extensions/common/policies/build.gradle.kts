plugins {
    `java-library`
}

dependencies {
    api(project(":spi:common-spi"))
    api(project(":spi:telemetry-service-spi"))
    api(libs.edc.spi.jsonld)
    implementation(libs.edc.spi.participant)
    implementation(libs.edc.spi.catalog)
    implementation(libs.edc.spi.contract)
    implementation(libs.edc.spi.core)
    implementation(libs.edc.spi.jwt)
    implementation(libs.edc.identitytrust.core)
    implementation(libs.edc.spi.policy.engine)
    implementation(libs.edc.spi.identitytrust)
    implementation(libs.edc.lib.util)
    api(project(":spi:federated-catalog-filter-spi"))
    testImplementation(libs.edc.core.junit)
    testImplementation(libs.edc.spi.policy.engine.lib)
    testImplementation(libs.edc.spi.policy.context)
    testImplementation(libs.edc.spi.policy.monitor)
}
