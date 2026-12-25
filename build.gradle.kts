// SPDX-License-Identifier: GPL-3.0-only
import com.android.build.api.dsl.CommonExtension

plugins {
    base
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
            lint.disable +=
                setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion", "OldTargetApi")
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

// The style is that of ktlint, whose version is pinned like any other. `ktlintFormat` repairs most of it
val ktlint = configurations.create("ktlint") {
    isCanBeConsumed = false
    attributes {
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
        attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
        attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.EXTERNAL))
        attribute(
            TargetJvmEnvironment.TARGET_JVM_ENVIRONMENT_ATTRIBUTE,
            objects.named(TargetJvmEnvironment.STANDARD_JVM),
        )
    }
}
dependencies { ktlint(libs.ktlint.cli) }

val kotlinFiles = fileTree(rootDir) {
    include("**/*.kt", "**/*.kts")
    exclude("**/build/**", "**/.*/**")
}

// Each file by its name. A pattern would have ktlint walk through build/ as well, where other tasks are at work
fun kotlinPaths(): CommandLineArgumentProvider {
    val files = kotlinFiles
    val root = rootDir
    return CommandLineArgumentProvider { files.map { it.relativeTo(root).path } }
}

val ktlintCheck = tasks.register<JavaExec>("ktlintCheck") {
    group = "verification"
    description = "Checks the style of all Kotlin files."
    classpath = ktlint
    mainClass = "com.pinterest.ktlint.Main"
    args("--relative")
    argumentProviders += kotlinPaths()
    inputs.files(kotlinFiles, file(".editorconfig")).withPathSensitivity(PathSensitivity.RELATIVE)
    // Nothing is made, but Gradle then knows that it need not run again
    val done = layout.buildDirectory.file("ktlint/checked")
    outputs.file(done)
    doLast { done.get().asFile.writeText("") }
}

tasks.register<JavaExec>("ktlintFormat") {
    group = "formatting"
    description = "Repairs the style of all Kotlin files, as far as that can be done without a thought."
    classpath = ktlint
    mainClass = "com.pinterest.ktlint.Main"
    // It opens the compiler's own classes
    jvmArgs("--add-opens=java.base/java.lang=ALL-UNNAMED")
    args("--relative", "--format")
    argumentProviders += kotlinPaths()
}

val specCheck = tasks.register<Exec>("specCheck") {
    group = "verification"
    description = "Checks that the copy of the protocol's specification is unchanged."
    commandLine("python3", "-B", "tools/spec.py", "check")
}

val releaseCheck = tasks.register<Exec>("releaseCheck") {
    group = "verification"
    description = "Tests the scripts that sign, verify and publish a release."
    commandLine("python3", "-I", "tools/release/test_release.py")
    // With what they read. It takes half a minute, and makes nothing
    inputs.files(
        fileTree("tools/release"),
        "tools/sdk.sh",
        "app/permissions.txt",
        "app/debug.keystore",
        "gradle.properties",
    )
        .withPathSensitivity(PathSensitivity.RELATIVE)
    val done = layout.buildDirectory.file("release/checked")
    outputs.file(done)
    doLast { done.get().asFile.writeText("") }
}

val docsCheck = tasks.register<Exec>("docsCheck") {
    group = "verification"
    description = "Checks the links in all documents, and that each module has an AGENTS.md."
    commandLine("python3", "-B", "tools/docs.py")
}

val docsCheckTest = tasks.register<Exec>("docsCheckTest") {
    group = "verification"
    description = "Checks that docsCheck finds what it is for."
    commandLine("python3", "-B", "tools/docs_test.py")
}

tasks.check { dependsOn(ktlintCheck, specCheck, docsCheck, docsCheckTest, releaseCheck) }
