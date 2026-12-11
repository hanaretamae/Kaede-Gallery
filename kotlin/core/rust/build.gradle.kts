plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.oxikt)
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

// When the active Rust toolchain lacks an Android target, the OxiKT plugin retries through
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

// The desktop app bundles the host library from OxiKT's debug-named cargo task, which builds with
// Cargo's unoptimized dev profile; indexing then runs about twice as slowly. Build that library
// with the release profile whenever a desktop package is requested, or when
// `-Pkaede.rust.release=true` asks for it; tests and `run` keep the faster-compiling dev profile.
val desktopPackagingTask = Regex(
    "(create(Release)?Distributable|run(Release)?Distributable|" +
        "package(Release)?(DistributionForCurrentOS|UberJarForCurrentOS|AppImage|Deb|Rpm|Msi|Exe|Dmg|Pkg))",
)
// Task names are matched in full; abbreviated names (`cD`) need `-Pkaede.rust.release=true`.
val desktopPackagingRequested = gradle.startParameter.taskNames.any { requested ->
    desktopPackagingTask.matches(requested.substringAfterLast(':'))
}
val rustReleaseForJvm = providers.gradleProperty("kaede.rust.release")
    .map(String::toBoolean)
    .orElse(desktopPackagingRequested)
// OxiKT sets each task's profile while registering it, so override it after evaluation.
afterEvaluate {
    tasks.withType<dev.oxikt.gradle.plugin.tasks.CargoBuildTask>().configureEach {
        if (name.endsWith("Debug") && !name.contains("Android")) {
            release.set(rustReleaseForJvm)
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
