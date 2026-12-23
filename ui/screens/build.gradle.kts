// SPDX-License-Identifier: GPL-3.0-only
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "org.troy_y.janus.screens"
}

dependencies {
    api(projects.core.model)
    implementation(projects.ui.glass)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.navigation3.runtime)
    implementation(libs.navigation3.ui)
    testImplementation(projects.testing.fakes)
    testImplementation(libs.junit)
}
