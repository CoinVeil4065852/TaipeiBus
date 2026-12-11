import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.isFile) {
        keystorePropsFile.inputStream().use { load(it) }
    }
}

val localPropsFile = rootProject.file("local.properties")
val localProps = Properties().apply {
    if (localPropsFile.isFile) {
        localPropsFile.inputStream().use { load(it) }
    }
}

fun resolveSigningValue(propKey: String, envKey: String): String? {
    return keystoreProps.getProperty(propKey)?.takeIf { it.isNotBlank() }
        ?: providers.environmentVariable(envKey).orNull?.takeIf { it.isNotBlank() }
}

val baseVersionName = "1.0"
val resolvedVersionCode = providers.gradleProperty("appVersionCode").orNull?.toIntOrNull()
    ?: providers.environmentVariable("APP_VERSION_CODE").orNull?.toIntOrNull()
    ?: 1
val resolvedVersionName = providers.gradleProperty("appVersionName").orNull?.takeIf { it.isNotBlank() }
    ?: providers.environmentVariable("APP_VERSION_NAME").orNull?.takeIf { it.isNotBlank() }
    ?: baseVersionName

val resolvedBackendBaseUrl = (
    localProps.getProperty("backendBaseUrl")?.takeIf { it.isNotBlank() }
        ?: providers.gradleProperty("backendBaseUrl").orNull?.takeIf { it.isNotBlank() }
        ?: providers.environmentVariable("BACKEND_BASE_URL").orNull?.takeIf { it.isNotBlank() }
        ?: "https://taipeibus.duckdns.org"
    ).trimEnd('/')

val resolvedBackendApiKey = localProps.getProperty("backendApiKey")?.takeIf { it.isNotBlank() }
    ?: providers.gradleProperty("backendApiKey").orNull?.takeIf { it.isNotBlank() }
    ?: providers.environmentVariable("BACKEND_API_KEY").orNull?.takeIf { it.isNotBlank() }
    ?: ""

android {
    namespace = "com.example.taipeibus"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.taipeibus"
        minSdk = 24
        targetSdk = 37
        versionCode = resolvedVersionCode
        versionName = resolvedVersionName

        buildConfigField("String", "BACKEND_BASE_URL", "\"$resolvedBackendBaseUrl\"")
        buildConfigField("String", "BACKEND_API_KEY", "\"$resolvedBackendApiKey\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    val releaseStorePath = resolveSigningValue("storeFile", "RELEASE_STORE_FILE")
    val releaseStorePassword = resolveSigningValue("storePassword", "RELEASE_STORE_PASSWORD")
    val releaseKeyAlias = resolveSigningValue("keyAlias", "RELEASE_KEY_ALIAS")
    val releaseKeyPassword = resolveSigningValue("keyPassword", "RELEASE_KEY_PASSWORD")
    val hasCustomReleaseKeystore = releaseStorePath != null &&
        rootProject.file(releaseStorePath).isFile &&
        releaseStorePassword != null &&
        releaseKeyAlias != null &&
        releaseKeyPassword != null

    signingConfigs {
        if (hasCustomReleaseKeystore) {
            create("release") {
                storeFile = rootProject.file(releaseStorePath)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            signingConfig = if (hasCustomReleaseKeystore) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
            ndk {
                abiFilters += "arm64-v8a"
            }
            optimization {
                enable = true
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    androidResources {
        noCompress += listOf("mbtiles", "pmtiles")
    }
}

dependencies {
    implementation(project(":composeApp"))
    implementation(project(":shared"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.maplibre.android.sdk)
    implementation(libs.okhttp)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
