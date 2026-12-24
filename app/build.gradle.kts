// SPDX-License-Identifier: GPL-3.0-only
import com.android.build.api.artifact.SingleArtifact

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "io.github.troymitchell.janus"
    defaultConfig {
        applicationId = "io.github.troymitchell.janus"
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    androidResources {
        // Those that the app has texts in. The libraries come with eighty more
        localeFilters += listOf("en", "zh")
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    testOptions.unitTests.isIncludeAndroidResources = true
}

/** Where a test finds the manifest that goes into a package, with what all libraries add. */
class MergedManifest(
    @get:Input val variant: String,
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) val file: Provider<RegularFile>,
) : CommandLineArgumentProvider {
    override fun asArguments() = listOf("-Dmanifest.$variant=${file.get().asFile}")
}

val manifests = mutableListOf<MergedManifest>()
androidComponents.onVariants { variant ->
    manifests += MergedManifest(variant.name, variant.artifacts.get(SingleArtifact.MERGED_MANIFEST))
}
tasks.withType<Test>().configureEach { jvmArgumentProviders.addAll(manifests) }

dependencies {
    implementation(projects.core.model)
    implementation(projects.core.watch)
    implementation(projects.platform.bluetooth)
    implementation(projects.platform.storage)
    implementation(projects.ui.glass)
    implementation(projects.ui.screens)
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
    implementation(libs.coroutines.android)
    implementation(libs.lifecycle.service)
    debugImplementation(projects.testing.fakes)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.junit)
    testImplementation(libs.coroutines.test)
    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.uiautomator)
}
