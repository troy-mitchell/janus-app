// SPDX-License-Identifier: GPL-3.0-only
import com.android.build.api.dsl.CommonExtension

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.wire) apply false
    alias(libs.plugins.roborazzi) apply false
}

// What every module has in common. A module's own file says only what is special to it.
subprojects {
    plugins.withType<com.android.build.gradle.BasePlugin> {
        extensions.configure<CommonExtension>("android") {
            compileSdk { version = release(37) { minorApiLevel = 2 } }
            defaultConfig.minSdk = 31
            compileOptions.sourceCompatibility = JavaVersion.VERSION_17
            compileOptions.targetCompatibility = JavaVersion.VERSION_17
            lint.warningsAsErrors = true
            lint.abortOnError = true
            // Told by a robot when there is one, not by a failing build of an old commit
            lint.disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion", "OldTargetApi")
        }
    }
    plugins.withId("org.jetbrains.kotlin.jvm") {
        extensions.configure<JavaPluginExtension> {
            sourceCompatibility = JavaVersion.VERSION_17
            targetCompatibility = JavaVersion.VERSION_17
        }
    }
    tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
        compilerOptions {
            jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
            allWarningsAsErrors = true
        }
    }
}
