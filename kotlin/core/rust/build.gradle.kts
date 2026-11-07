plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.uniffi.kotlin.multiplatform)
}

val nixBindgenSource = providers.gradleProperty("kaede.uniffi.bindgenSource").orNull

uniffi {
    nixBindgenSource?.let { sourcePath ->
        bindgenFromPath(rootProject.layout.projectDirectory.dir("$sourcePath/bindgen"))
    }
    generateFromLibrary {
        packageName = "com.hanaretamae.kaede.core.rust"
    }
}

cargo {
    packageDirectory = rootProject.layout.projectDirectory.dir("../crates/gallery-ffi")
    ndkVersion = "28.2.13676358"
}

// When the active Rust toolchain lacks an Android target, the uniffi plugin retries through
// `rustup target add` and fails with an unrelated StackOverflowError. Check the target first.
val androidRustTargets = mapOf(
    "Aarch64Android" to "aarch64-linux-android",
    "X64Android" to "x86_64-linux-android",
    "Armv7Android" to "armv7-linux-androideabi",
    "X86Android" to "i686-linux-android",
)
tasks.matching { it.name.startsWith("cargoBuild") && it.name.contains("Android") }.configureEach {
    val variant = name.removePrefix("cargoBuild")
    val target = androidRustTargets.entries.firstOrNull { variant.startsWith(it.key) }?.value
        ?: return@configureEach
    doFirst {
        val rustc = System.getenv("RUSTC") ?: "rustc"
        val process = ProcessBuilder(rustc, "--print", "sysroot").start()
        val sysroot = process.inputStream.bufferedReader().readText().trim()
        if (process.waitFor() != 0 || !File(sysroot, "lib/rustlib/$target/lib").isDirectory) {
            throw GradleException(
                "Rust target $target is not available to $rustc. Android builds use the " +
                    "Rustup toolchain with the Android targets; run " +
                    "`source tools/android-rust-env.sh` inside nix develop first.",
            )
        }
    }
}

kotlin {
    android {
        namespace = "com.hanaretamae.kaede.core.rust"
        compileSdk = 37
        buildToolsVersion = "37.0.0"
        minSdk = 21
        withHostTestBuilder { }.configure { }
    }
    jvm()

    sourceSets {
        androidMain.dependencies {
            implementation(libs.androidx.media3.effect)
            implementation(libs.androidx.media3.exoplayer)
            implementation(libs.androidx.media3.inspector.frame)
        }
        commonMain.dependencies {
            api(project(":core:model"))
            api(project(":core:repository"))
            implementation(libs.kotlinx.coroutines.core)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}
