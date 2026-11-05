plugins {
    `java-library`
}

dependencies {
    api(project(":spi:common-spi"))
    api(project(":spi:telemetry-service-spi"))
    api(libs.edc.spi.jsonld)
    implementation(libs.edc.spi.validator)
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
    testImplementation(libs.edc.lib.jsonld)
    testImplementation(libs.edc.spi.policy.engine.lib)
    testImplementation(libs.edc.spi.policy.context)
    testImplementation(libs.edc.spi.policy.monitor)
    testImplementation(libs.edc.core.runtime)
    testImplementation(libs.edc.api.policy.definition)
    testImplementation(libs.edc.lib.validator)
    testImplementation(libs.edc.lib.transform)
    testImplementation(libs.edc.spi.transform)
    testImplementation(libs.edc.spi.control.plane.transform)
    testImplementation(libs.edc.spi.controlplane)
    testImplementation(libs.edc.participant.context.single.spi)
    testImplementation(libs.jakarta.rsApi)
}
