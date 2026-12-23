// SPDX-License-Identifier: GPL-3.0-only
plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "org.troy_y.janus.bluetooth"
}

dependencies {
    api(projects.core.model)
    implementation(libs.core.ktx)
    implementation(libs.coroutines.android)
    testImplementation(libs.junit)
}
