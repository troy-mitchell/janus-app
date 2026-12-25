// SPDX-License-Identifier: GPL-3.0-only
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.roborazzi)
}

android {
    namespace = "io.github.troymitchell.janus.screens"
    // The played watch, for the tests on the computer and for the gallery on a device
    sourceSets {
        getByName("test").kotlin.directories.add("src/play/kotlin")
        getByName("androidTest").kotlin.directories.add("src/play/kotlin")
    }
    testOptions.unitTests {
        isIncludeAndroidResources = true
        all { test ->
            test.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
            // Those of `ReadmeShots`. The rest is in src/test/screenshots, which the plugin knows
            test.inputs.dir(rootProject.layout.projectDirectory.dir("docs/images"))
                .withPathSensitivity(PathSensitivity.RELATIVE)
            // Pictures to look at closely: -Pjanus.shots.large
            providers.gradleProperty("janus.shots.large").orNull?.let { test.systemProperty("janus.shots.large", it) }
        }
    }
}

roborazzi {
    outputDir = layout.projectDirectory.dir("src/test/screenshots")
}

// The pictures in src/test/screenshots are the reference: `recordRoborazziDebug` makes them anew
tasks.named("check") { dependsOn("verifyRoborazziDebug") }

dependencies {
    api(projects.core.model)
    implementation(projects.ui.glass)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.navigation3.runtime)
    implementation(libs.navigation3.ui)
    debugImplementation(libs.compose.ui.test.manifest)
    androidTestImplementation(libs.activity.compose)
    testImplementation(projects.testing.fakes)
    testImplementation(testFixtures(projects.ui.glass))
    testImplementation(libs.activity.compose)
    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.compose.ui.test.junit4)
}
