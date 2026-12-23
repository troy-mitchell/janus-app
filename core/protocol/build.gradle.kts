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
}

// The schemas of the specification's copy. Drafts are not compiled.
wire {
    sourcePath {
        srcDir(rootProject.layout.projectDirectory.dir("spec/proto"))
        include("janus/companion/v1/*.proto")
    }
    kotlin {}
}
