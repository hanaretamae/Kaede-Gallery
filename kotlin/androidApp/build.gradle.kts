plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.androidx.baselineprofile)
}

private val releaseVersion = rootProject.version.toString()
private val releaseVersionMatch =
    Regex("(\\d+)\\.(\\d+)\\.(\\d+)(?:(b|rc)([1-9][0-9]{0,2}))?").matchEntire(releaseVersion)
        ?: error("VERSION must use MAJOR.MINOR.PATCH with an optional bN or rcN suffix.")
private val releaseVersionParts = (1..3).map { releaseVersionMatch.groupValues[it].toLong() }
private val prereleaseKind = releaseVersionMatch.groupValues[4]
private val prereleaseNumber = releaseVersionMatch.groupValues[5]
    .takeIf(String::isNotEmpty)
    ?.toLong()
private val releaseVersionCodeBase =
    releaseVersionParts[0] * 1_000_000L + releaseVersionParts[1] * 1_000L + releaseVersionParts[2]
private val releaseVersionCodeSuffix = when (prereleaseKind) {
    "b" -> prereleaseNumber ?: error("Beta VERSION is missing its suffix.")
    "rc" -> 898L + requireNotNull(prereleaseNumber) { "RC VERSION is missing its suffix." }
    else -> 999L
}

require(releaseVersionParts[1] < 1_000L && releaseVersionParts[2] < 1_000L) {
    "VERSION minor and patch components must be below 1000."
}
require(
    when (prereleaseKind) {
        "b" -> prereleaseNumber != null && prereleaseNumber in 1L..898L
        "rc" -> prereleaseNumber != null && prereleaseNumber in 1L..100L
        else -> true
    },
) {
    "VERSION must use b1 through b898 or rc1 through rc100 before the final release."
}
private val releaseVersionCodeLong = releaseVersionCodeBase * 1_000L + releaseVersionCodeSuffix
require(releaseVersionCodeLong in 1L..2_100_000_000L) {
    "VERSION produces an Android versionCode outside the supported range."
}
private val releaseVersionCode = releaseVersionCodeLong.toInt()
private val composeResourceAssets = layout.buildDirectory.dir("generated/compose-resource-assets")
private val copyComposeResourcesForAndroid = tasks.register<Copy>("copyComposeResourcesForAndroid") {
    val uiApp = project(":ui:app")
    dependsOn(uiApp.tasks.named("generateGalleryBranding"))
    from(uiApp.layout.buildDirectory.dir("generated/brandingResources"))
    into(
        composeResourceAssets.map {
            it.dir("composeResources/com.hanaretamae.kaede.ui.gallery.resources")
        },
    )
}

android {
    namespace = "com.hanaretamae.kaede.android"
    compileSdk = 37
    compileSdkMinor = 1
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "com.hanaretamae.kaede"
        minSdk = 24
        targetSdk = 36
        versionCode = releaseVersionCode
        versionName = releaseVersion
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk {
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "x86_64")
            isUniversalApk = true
        }
    }

    signingConfigs {
        create("release") {
            storeFile = providers.environmentVariable("ANDROID_KEYSTORE_PATH").orNull?.let(::file)
            storePassword = providers.environmentVariable("ANDROID_KEYSTORE_PASSWORD").orNull
            keyAlias = providers.environmentVariable("ANDROID_KEY_ALIAS").orNull
            keyPassword = providers.environmentVariable("ANDROID_KEY_PASSWORD").orNull
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".kmpdebug"
        }
        getByName("release") {
            signingConfig = signingConfigs.getByName("release")
            // R8 shrinks and optimizes the app code and drops unused resources.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
        create("acceptance") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".kmpacceptance"
            matchingFallbacks += listOf("debug")
        }
    }

    sourceSets.getByName("main").assets.directories.add(rootProject.file("shared-assets").path)
    sourceSets.getByName("main").assets.directories.add(
        composeResourceAssets.get().asFile.path,
    )
    sourceSets.getByName("main").assets.directories.add(
        rootProject.layout.buildDirectory.dir("generated/distribution-assets").get().asFile.path,
    )

    // Instrumented tests read only the fictional repository fixture.
    sourceSets.getByName("androidTest").assets.directories.add(
        rootProject.file("../testdata").path,
    )

    buildFeatures {
        compose = true
    }

    tasks.configureEach {
        if ((name.startsWith("merge") && name.endsWith("Assets")) ||
            name.contains("lintVital", ignoreCase = true)
        ) {
            dependsOn(rootProject.tasks.named("prepareDistributionNotices"))
            dependsOn(copyComposeResourcesForAndroid)
        }
    }
}

dependencies {
    implementation(project(":core:repository"))
    implementation(project(":core:rust"))
    implementation(project(":core:settings"))
    implementation(project(":ui:app"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.compose.foundation.android)
    implementation(libs.compose.material.icons.extended)
    implementation(libs.compose.material3.android)
    implementation(libs.compose.ui.android)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.media3.exoplayer)
    // Installs the Baseline Profile on devices whose app store does not.
    implementation(libs.androidx.profileinstaller)
    baselineProfile(project(":baselineprofile"))
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.compose.ui.test.junit4.android) {
        // Annotation-only; keep the version already resolved for the app.
        exclude(group = "com.google.errorprone", module = "error_prone_annotations")
    }
    debugImplementation(libs.compose.ui.test.manifest)
}
