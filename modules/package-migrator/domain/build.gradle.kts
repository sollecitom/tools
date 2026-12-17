plugins {
    id("sollecitom.kotlin-domain-conventions")
}

dependencies {
    implementation(libs.swissknife.logger.core)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.assertk)
    testRuntimeOnly(libs.junit.platform.launcher)
}
