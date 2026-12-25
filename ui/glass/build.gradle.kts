// SPDX-License-Identifier: GPL-3.0-only
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.roborazzi)
}

android {
    namespace = "io.github.troymitchell.janus.glass"
    // How a reference picture is taken, for the screens as well
    testFixtures { enable = true }
    testOptions.unitTests {
        isIncludeAndroidResources = true
        all { test ->
            test.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
            // `DesignTest` compares its tables with the theme
            val design = rootProject.layout.projectDirectory.file("docs/design.md")
            test.inputs.file(design).withPathSensitivity(PathSensitivity.RELATIVE)
            test.systemProperty("design", design.asFile.path)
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
    api(platform(libs.compose.bom))
    api(libs.compose.foundation)
    api(libs.compose.animation)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.navigationevent.compose)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)
    testFixturesApi(libs.compose.ui.test.junit4)
    testFixturesImplementation(platform(libs.compose.bom))
    testFixturesImplementation(libs.roborazzi)
    testImplementation(libs.activity.compose)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.compose.ui.test.junit4)
}
