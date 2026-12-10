import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// ---------------------------------------------------------------------------------------------
// Versioning: android/version.properties is the single source of truth.
// ---------------------------------------------------------------------------------------------
val versionProps = Properties().apply { rootProject.file("version.properties").inputStream().use { load(it) } }
val appVersionName: String = versionProps.getProperty("VERSION_NAME")
val semver = Regex("""^(\d+)\.(\d+)\.(\d+)$""").matchEntire(appVersionName)
    ?: error("VERSION_NAME must be MAJOR.MINOR.PATCH, got '$appVersionName'")
val (vMajor, vMinor, vPatch) = semver.destructured.toList().map { it.toInt() }
require(vMinor < 1000 && vPatch < 1000) { "MINOR and PATCH must be < 1000" }
val appVersionCode = vMajor * 1_000_000 + vMinor * 1_000 + vPatch

// ---------------------------------------------------------------------------------------------
// Update trust anchors (passed by the release workflow; never secrets).
//   -Phabitz.githubRepo=OWNER/REPO            → manifest + allowed APK URL prefix (GitHub Releases)
//   -Phabitz.releaseCertSha256=<64 hex chars> → pinned release signing certificate
// Without them the build still works, but in-app update checks report "not configured".
// ---------------------------------------------------------------------------------------------
val githubRepo: String = (findProperty("habitz.githubRepo") as String?)?.trim().orEmpty()
require(githubRepo.isEmpty() || Regex("""^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$""").matches(githubRepo)) {
    "habitz.githubRepo must look like OWNER/REPO"
}
val releaseCertSha256: String = (findProperty("habitz.releaseCertSha256") as String?)
    ?.replace(":", "")?.trim()?.lowercase().orEmpty()
require(releaseCertSha256.isEmpty() || Regex("^[0-9a-f]{64}$").matches(releaseCertSha256)) {
    "habitz.releaseCertSha256 must be a SHA-256 hex fingerprint"
}
val updateManifestUrl = if (githubRepo.isNotEmpty()) "https://github.com/$githubRepo/releases/latest/download/update-manifest.json" else ""
val updateApkUrlPrefix = if (githubRepo.isNotEmpty()) "https://github.com/$githubRepo/releases/download/" else ""
val socialApiBaseUrl: String = (findProperty("habitz.socialApiBaseUrl") as String?)?.trim()?.trimEnd('/')
    ?.let { "$it/" } ?: ""
require(socialApiBaseUrl.isEmpty() || socialApiBaseUrl.startsWith("https://")) { "habitz.socialApiBaseUrl must use https://" }

// ---------------------------------------------------------------------------------------------
// Release signing: read ONLY from environment variables (GitHub Actions secrets or a local shell).
// The keystore file is never stored in the repository.
// ---------------------------------------------------------------------------------------------
val keystorePath: String? = System.getenv("HABITZ_KEYSTORE_FILE")
val hasReleaseSigning = !keystorePath.isNullOrBlank() && file(keystorePath).exists() &&
    !System.getenv("HABITZ_KEYSTORE_PASSWORD").isNullOrEmpty() &&
    !System.getenv("HABITZ_KEY_ALIAS").isNullOrEmpty() &&
    !System.getenv("HABITZ_KEY_PASSWORD").isNullOrEmpty()

android {
    namespace = "com.habitztrackz.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.habitztrackz.app"
        minSdk = 28
        targetSdk = 35
        versionCode = appVersionCode
        versionName = appVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }

        buildConfigField("String", "SOCIAL_API_BASE_URL", "\"$socialApiBaseUrl\"")
        buildConfigField("String", "UPDATE_MANIFEST_URL", "\"$updateManifestUrl\"")
        buildConfigField("String", "UPDATE_APK_URL_PREFIX", "\"$updateApkUrlPrefix\"")
        buildConfigField("String", "RELEASE_CERT_SHA256", "\"$releaseCertSha256\"")
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(keystorePath!!)
                storePassword = System.getenv("HABITZ_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("HABITZ_KEY_ALIAS")
                keyPassword = System.getenv("HABITZ_KEY_PASSWORD")
                enableV1Signing = false // minSdk 28: v1 (JAR) signing is unnecessary; Android 9+ verifies v2/v3
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        release {
            if (hasReleaseSigning) signingConfig = signingConfigs.getByName("release")
            isDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    sourceSets {
        // Exported Room schemas are needed by MigrationTestHelper in instrumented tests.
        getByName("androidTest").assets.srcDirs(files("$projectDir/schemas"))
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
    arg("room.incremental", "true")
    arg("room.generateKotlin", "true")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.google.material)
    implementation(libs.androidx.splashscreen)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.navigation.compose)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.biometric)

    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)

    implementation(libs.retrofit)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.coil.compose)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
    androidTestImplementation(libs.androidx.room.testing)
    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)
}
