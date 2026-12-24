// SPDX-License-Identifier: GPL-3.0-only
plugins {
    alias(libs.plugins.kotlin.jvm)
}

dependencies {
    api(projects.core.model)
    api(projects.core.protocol)
    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.turbine)
}
