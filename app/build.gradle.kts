// SPDX-License-Identifier: GPL-3.0-only
import com.android.build.api.artifact.SingleArtifact
import groovy.json.JsonSlurper
import java.io.ByteArrayOutputStream
import org.gradle.api.artifacts.component.ModuleComponentIdentifier

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

/** The version of a development build: the next number and the commit, "-dirty" with changes, "dev" without git. */
abstract class DevelopmentVersion : ValueSource<String, DevelopmentVersion.Parameters> {
    interface Parameters : ValueSourceParameters {
        val number: Property<String>
        val root: DirectoryProperty
    }

    @get:Inject
    abstract val processes: ExecOperations

    override fun obtain(): String {
        val root = parameters.root.get().asFile
        // A copy of the tree inside of another repository is not that one's commit
        val commit = if (root.resolve(".git").exists()) git(root, "rev-parse", "--short=7", "HEAD") else null
        val changed = commit != null && git(root, "status", "--porcelain") != ""
        return "${parameters.number.get()}-${commit ?: "dev"}${if (changed) "-dirty" else ""}"
    }

    private fun git(root: File, vararg command: String): String? {
        val said = ByteArrayOutputStream()
        return try {
            processes.exec {
                commandLine("git", "-C", root.path, *command)
                standardOutput = said
                errorOutput = ByteArrayOutputStream()
            }
            said.toString(Charsets.UTF_8).trim()
        } catch (_: GradleException) {
            null
        }
    }
}

/**
 * What Android compares to tell an update: 0.0.1 is 19. The last digit is 9 for a release and 0 for a
 * development build of the same number, so that the release updates it. tools/release/release.py has the
 * same sum.
 */
fun versionCode(number: String, release: Boolean): Int {
    val form = Regex("""(0|[1-9]\d{0,2})\.(0|[1-9]\d{0,2})\.(0|[1-9]\d{0,2})""")
    val (major, minor, patch) = form.matchEntire(number)?.destructured?.toList()?.map(String::toInt)
        ?: throw GradleException("a version is three numbers below 1000, such as 0.0.1, and not $number")
    if (major >= 200 ||
        major + minor + patch == 0
    ) {
        throw GradleException("a version is 0.0.1 to 199.999.999, not $number")
    }
    return ((major * 1000 + minor) * 1000 + patch) * 10 + if (release) 9 else 0
}

// -Pjanus.version makes a release. Read while configuring, so that a wrong one stops at once. The commit is
// not: Gradle may keep the configuration and still ask git each time
val release = providers.gradleProperty("janus.version").orNull
val number = release ?: providers.gradleProperty("janus.version.next").get()
val named: Provider<String> =
    if (release != null) {
        provider { release }
    } else {
        providers.of(DevelopmentVersion::class) {
            parameters.number = number
            parameters.root = rootDir
        }
    }

android {
    namespace = "io.github.troymitchell.janus"
    defaultConfig {
        applicationId = "io.github.troymitchell.janus"
        targetSdk = 36
        versionCode = versionCode(number, release != null)
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    androidResources {
        // Those that the app has texts in. The libraries come with eighty more
        localeFilters += listOf("en", "zh")
    }
    signingConfigs {
        // In the repository on purpose, with the passwords every debug key has: each debug build updates the
        // last one, wherever it was made. It protects nothing. The release is signed after the build, by
        // tools/release/sign.py, and Gradle never sees that key
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }
    buildTypes {
        debug {
            // Another app to Android, which can be on a phone beside the release
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    testOptions.unitTests.isIncludeAndroidResources = true
}

/** A file that a test finds by the system property [name]. */
class ForTest(
    @get:Input val name: String,
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) val file: Provider<RegularFile>,
) : CommandLineArgumentProvider {
    override fun asArguments() = listOf("-D$name=${file.get().asFile}")
}

val forTests = mutableListOf(ForTest("permissions", provider { layout.projectDirectory.file("permissions.txt") }))
androidComponents.onVariants { variant ->
    variant.outputs.forEach { it.versionName = named }
    // The manifest that goes into a package, with what all libraries add
    forTests += ForTest("manifest.${variant.name}", variant.artifacts.get(SingleArtifact.MERGED_MANIFEST))
}
tasks.withType<Test>().configureEach { jvmArgumentProviders.addAll(forTests) }

/** Stops at a library without its licence on the licences page, and at an entry for one that is gone. */
abstract class CheckLicences : DefaultTask() {
    /** group:module of all that others have made and the release contains. */
    @get:Input
    abstract val libraries: SetProperty<String>

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val licences: DirectoryProperty

    /** The app's own licence, of which the page shows a copy. */
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val own: RegularFileProperty

    /** Nothing is made, but Gradle then knows that it need not run again. */
    @get:OutputFile
    abstract val done: RegularFileProperty

    @TaskAction
    fun check() {
        val directory = licences.get().asFile

        @Suppress("UNCHECKED_CAST")
        val entries = JsonSlurper().parse(directory.resolve("list.json")) as List<Map<String, Any>>
        val listed = entries.flatMap { it["libraries"] as? List<*> ?: emptyList<Any>() }.map(Any?::toString)
        val texts = entries.flatMap { it["texts"] as List<*> }.map { "$it.txt" }.toSet()
        val there = directory.list().orEmpty().toSet() - "list.json"
        val wrong = (libraries.get() - listed.toSet()).sorted().map { "$it is in the release and not in the list" } +
            (listed.toSet() - libraries.get()).sorted().map { "$it is in the list and not in the release" } +
            listed.groupBy { it }.filterValues { it.size > 1 }.keys.map { "$it is in the list twice" } +
            (texts - there).map { "$it is named in the list and is not there" } +
            (there - texts).map { "$it is there and nothing in the list names it" } +
            listOf("GPL-3.0-only.txt is not the same as LICENSE")
                .filter { directory.resolve("GPL-3.0-only.txt").readText() != own.get().asFile.readText() }
        if (wrong.isNotEmpty()) {
            throw GradleException(
                "The licences page is not that of this release. Look at the library's licence and notices, then " +
                    "correct ${directory.resolve("list.json")}:\n  " + wrong.joinToString("\n  "),
            )
        }
        done.get().asFile.writeText("")
    }
}

val checkLicences = tasks.register<CheckLicences>("checkLicences") {
    group = "verification"
    description = "Checks that the licences page has an entry for each library in the release."
    // Those with a file of their own: a list of versions, or a name for what has another on Android, has none
    libraries = configurations.named("releaseRuntimeClasspath").flatMap { classpath ->
        classpath.incoming.artifactView { componentFilter { it is ModuleComponentIdentifier } }.artifacts
            .resolvedArtifacts.map { artifacts ->
                artifacts.map { it.id.componentIdentifier }.filterIsInstance<ModuleComponentIdentifier>()
                    .map { "${it.group}:${it.module}" }.toSet()
            }
    }
    licences = rootProject.layout.projectDirectory.dir("ui/screens/src/main/assets/licences")
    own = rootProject.layout.projectDirectory.file("LICENSE")
    done = layout.buildDirectory.file("licences/checked")
}
tasks.check { dependsOn(checkLicences) }
tasks.named { it == "preReleaseBuild" }.configureEach { dependsOn(checkLicences) }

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
