import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.jar.JarFile
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.jetbrains.compose.desktop.application.dsl.AotMode

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.jetbrains.compose)
    alias(libs.plugins.compose.compiler)
}

sourceSets.main {
    resources.srcDir(rootProject.file("shared-assets"))
    resources.srcDir(rootProject.layout.buildDirectory.dir("generated/distribution-assets"))
}

tasks.named("processResources") {
    dependsOn(rootProject.tasks.named("prepareDistributionNotices"))
}

val targetLinuxArchitecture = providers.gradleProperty("kaede.desktop.linuxArchitecture").orNull
val windowsHost = System.getProperty("os.name").startsWith("Windows", ignoreCase = true)
val desktopAotEnabled = targetLinuxArchitecture == null &&
    providers.gradleProperty("kaede.desktop.aot").map(String::toBoolean).getOrElse(true)
val targetDesktopDependency = when (targetLinuxArchitecture) {
    null -> null
    "aarch64" -> "org.jetbrains.compose.desktop:desktop-jvm-linux-arm64:${libs.versions.compose.multiplatform.get()}"
    else -> error("Unsupported Kaede Linux desktop architecture: $targetLinuxArchitecture")
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:repository"))
    implementation(project(":core:settings"))
    implementation(project(":core:rust"))
    implementation(project(":ui:app"))
    if (targetDesktopDependency == null) {
        implementation(compose.desktop.currentOs)
    } else {
        implementation(targetDesktopDependency)
    }
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)
    implementation(libs.material.kolor.material3)
    implementation(libs.jna)
    implementation(libs.composemediaplayer) {
        // composemediaplayer publishes the coroutines test library as a runtime dependency
        // without referencing it; keep it out of the packaged app.
        exclude(group = "org.jetbrains.kotlinx", module = "kotlinx-coroutines-test")
        exclude(group = "org.jetbrains.kotlinx", module = "kotlinx-coroutines-test-jvm")
    }
    testImplementation(kotlin("test"))
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(compose.desktop.uiTestJUnit4)
}

compose.desktop {
    application {
        mainClass = "com.hanaretamae.kaede.desktop.MainKt"
        jvmArgs += "--enable-native-access=ALL-UNNAMED"
        nativeDistributions {
            windows {
                iconFile.set(rootProject.file("shared-assets/branding/kaede-gallery-icon.ico"))
            }
        }
        // Packages use the release build type (`createReleaseDistributable`): ProGuard shrinks and
        // optimizes the app classes without obfuscating them, and the JDK AOT cache, recorded by
        // running the packaged app once with a fictional Vault, speeds up startup.
        buildTypes.release {
            proguard {
                configurationFiles.from(project.file("proguard-rules.pro"))
                obfuscate.set(false)
                // ProGuard 7.8 inlining writes duplicate local-variable entries into Compose classes,
                // which the JVM rejects; shrinking alone is safe.
                optimize.set(false)
            }
            // A cross-built package cannot run on the build machine to record the cache.
            if (desktopAotEnabled) {
                aot {
                    // The Windows release is a ZIP, which stores file times in local time, so a
                    // prebuilt cache would not match the extracted JARs. There the JVM writes a
                    // class archive on first launch and rewrites it when it no longer matches.
                    mode = if (windowsHost) AotMode.AppCdsAuto else AotMode.AotPrebuild
                }
            }
        }
    }
}

tasks.configureEach {
    if (name == "createReleaseDistributable") {
        val skikoRuntime = aarch64SkikoRuntimeFiles ?: return@configureEach
        // jpackage extracts the host Skiko library during a cross-build. Use the target library
        // from the same Skiko runtime that Gradle resolved for this app.
        val appLibDirectory =
            layout.buildDirectory.dir("compose/binaries/main-release/app/desktopApp/lib/app")
        inputs.files(skikoRuntime)
        doLast {
            val appLibDir = appLibDirectory.get().asFile
            JarFile(skikoRuntime.singleFile).use { runtime ->
                for (name in listOf("libskiko-linux-arm64.so", "libskiko-linux-arm64.so.sha256")) {
                    val entry = requireNotNull(runtime.getJarEntry(name)) { "Skiko runtime is missing $name" }
                    runtime.getInputStream(entry).use { input ->
                        Files.copy(input, appLibDir.resolve(name).toPath(), StandardCopyOption.REPLACE_EXISTING)
                    }
                }
            }
            Files.deleteIfExists(appLibDir.resolve("libskiko-linux-x64.so").toPath())
            Files.deleteIfExists(appLibDir.resolve("libskiko-linux-x64.so.sha256").toPath())
        }
    }
}

val aarch64SkikoRuntimeFiles: FileCollection? get() = if (targetLinuxArchitecture == "aarch64") {
    configurations.runtimeClasspath.get().incoming.artifactView {
        componentFilter { component ->
            component is ModuleComponentIdentifier &&
                component.group == "org.jetbrains.skiko" &&
                component.module == "skiko-awt-runtime-all"
        }
    }.files
} else {
    null
}
