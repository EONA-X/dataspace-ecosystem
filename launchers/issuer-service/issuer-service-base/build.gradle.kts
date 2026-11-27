plugins {
    `java-library`
}

dependencies {
    runtimeOnly(project(":extensions:common:vc-revocation-patch"))
    runtimeOnly(project(":extensions:common:participant-context-single-vault-seed"))
    runtimeOnly(project(":extensions:issuer-service:membership-attestation-api"))
    runtimeOnly(project(":extensions:issuer-service:domain-attestation-api"))

    runtimeOnly(libs.edc.issuerservice.db.attestations)
    runtimeOnly(libs.edc.issuerservice.bom) {
        // The BOM still references issuer-admin-api-authentication, which is no longer published in 0.18 (resolution fails
        // without this exclude). Its role moved to identityhub-api-authentication (scope-based, registered on the identity
        // context), which the BOM now pulls: excluded like in identity-hub-base, no authentication is enforced here.
        exclude(group = "org.eclipse.edc", module = "issuer-admin-api-authentication")
        exclude(group = "org.eclipse.edc", module = "identityhub-api-authentication")
        exclude(group = "org.eclipse.edc", module = "identityhub-api-authorization")
    }
    runtimeOnly(libs.bundles.connector)
    // EDC 0.16 no longer gets the RevocationServiceRegistry from IdentityHub.
    runtimeOnly(libs.edc.iam.verifiablecredentials)
}

edcBuild {
    publish.set(false)
}