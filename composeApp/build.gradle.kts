import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import java.security.MessageDigest

abstract class GenerateWebResourcesHashTask : DefaultTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val resourcesDir: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        val rootDir = resourcesDir.get().asFile
        val digest = MessageDigest.getInstance("SHA-256")
        if (rootDir.exists()) {
            rootDir.walkTopDown()
                .filter { it.isFile }
                .sortedBy { it.relativeTo(rootDir).invariantSeparatorsPath }
                .forEach { file ->
                    val relPath = file.relativeTo(rootDir).invariantSeparatorsPath
                    digest.update(relPath.toByteArray(Charsets.UTF_8))
                    digest.update(0.toByte())
                    digest.update(file.readBytes())
                    digest.update(0.toByte())
                }
        }
        val hash = digest.digest().joinToString("") { b ->
            val v = b.toInt() and 0xFF
            v.toString(16).padStart(2, '0')
        }.take(12)

        val outFile = outputDir.get().asFile.resolve("com/example/taipeibus/WebBuildConfig.kt")
        outFile.parentFile.mkdirs()
        outFile.writeText(
            """
            package com.example.taipeibus

            internal const val WEB_RESOURCES_HASH: String = "$hash"
            """.trimIndent() + "\n",
        )
    }
}

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
}

val skipWasm = providers.gradleProperty("skipWasm")
    .map { it.toBoolean() }
    .getOrElse(false)

val webMapAssetsDir = layout.buildDirectory.dir("generated/webMapAssets")

val generateWebResourcesHash by tasks.registering(GenerateWebResourcesHashTask::class) {
    resourcesDir.set(layout.projectDirectory.dir("src/commonMain/composeResources"))
    outputDir.set(layout.buildDirectory.dir("generated/webResourcesHash/kotlin"))
}

val syncWebMapAssets by tasks.registering(Sync::class) {
    from(rootProject.layout.projectDirectory.dir("app/src/main/assets")) {
        include("taipei_3d_style.json", "taipei_metro.json", "sprites/**")
    }
    into(webMapAssetsDir.map { it.dir("assets") })
}

kotlin {
    androidLibrary {
        namespace = "com.example.taipeibus.compose"
        compileSdk = 37
        minSdk = 24

        androidResources {
            enable = true
        }

        withHostTestBuilder {
        }.configure {
            isIncludeAndroidResources = true
        }
    }

    if (!skipWasm) {
        @OptIn(ExperimentalWasmDsl::class)
        wasmJs {
            outputModuleName.set("taipeiBusWeb")
            browser {
                commonWebpackConfig {
                    outputFileName = "taipeiBusWeb.js"
                    cssSupport {
                        enabled.set(true)
                    }
                }
            }
            binaries.executable()
        }
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":shared"))
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.ui)
            implementation(compose.components.resources)
            implementation(libs.jetbrains.lifecycle.viewmodel)
            implementation(libs.jetbrains.lifecycle.viewmodel.compose)
            implementation(libs.jetbrains.lifecycle.runtime.compose)
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
        }

        commonTest.dependencies {
            implementation(kotlin("test"))
        }

        androidMain.dependencies {
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
            implementation("com.squareup.okhttp3:okhttp:5.5.1")
            implementation("org.maplibre.gl:android-sdk:13.7.1")
            implementation("androidx.core:core-ktx:1.18.0")
            implementation("androidx.activity:activity-compose:1.12.2")
            implementation(libs.gson)
        }

        val androidHostTest by getting {
            dependencies {
                implementation("junit:junit:4.13.2")
            }
        }

        if (!skipWasm) {
            wasmJsMain {
                languageSettings.optIn("kotlin.js.ExperimentalWasmJsInterop")
                kotlin.srcDir(generateWebResourcesHash.map { it.outputDir })
                resources.srcDir(webMapAssetsDir)
                dependencies {
                    implementation(libs.kotlinx.browser)
                    implementation(npm("maplibre-gl", "6.22.0"))
                    implementation(npm("taipeibus-web-bridge", file("src/wasmJsMain/js")))
                }
            }
        }
    }
}

compose.resources {
    publicResClass = true
    packageOfResClass = "taipeibus.composeapp.generated.resources"
    generateResClass = always
}

if (!skipWasm) {
    tasks.named("wasmJsProcessResources") {
        dependsOn(syncWebMapAssets)
    }
    listOf("wasmJsBrowserProductionWebpack", "wasmJsBrowserDevelopmentWebpack").forEach { taskName ->
        tasks.matching { it.name == taskName }.configureEach {
            inputs.dir(layout.projectDirectory.dir("src/wasmJsMain/js"))
        }
    }
}
