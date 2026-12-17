plugins {
    id("sollecitom.kotlin-wiring-conventions")
}

dependencies {
    implementation(projects.toolsPackageMigratorDomain)

    runtimeOnly(libs.swissknife.logger.slf4j.adapter)
}
