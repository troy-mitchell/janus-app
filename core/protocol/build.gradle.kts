// SPDX-License-Identifier: GPL-3.0-only
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.wire)
}

dependencies {
    api(libs.coroutines.core)
    api(libs.wire.runtime)
    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    // Reads the values in the conformance vectors, which are in protobuf's JSON form
    testImplementation(libs.wire.moshi.adapter)
}

tasks.test {
    val vectors = rootProject.layout.projectDirectory.dir("spec/vectors")
    inputs.dir(vectors).withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("vectors", vectors.asFile.path)
}

// The schemas of the specification's copy. Drafts are not compiled.
wire {
    sourcePath {
        srcDir(rootProject.layout.projectDirectory.dir("spec/proto"))
        include("janus/companion/v1/*.proto")
    }
    kotlin {}
}
