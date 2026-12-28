plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

fun signingProperty(name: String): String? =
    providers.gradleProperty(name).orNull?.takeIf { it.isNotBlank() }

val keystoreFile = signingProperty("RAGINI_KEYSTORE_FILE")
val keystorePassword = signingProperty("RAGINI_KEYSTORE_PASSWORD")
val releaseKeyAlias = signingProperty("RAGINI_KEY_ALIAS")
val releaseKeyPassword = signingProperty("RAGINI_KEY_PASSWORD")
val hasReleaseKey = keystoreFile != null && keystorePassword != null &&
    releaseKeyAlias != null && releaseKeyPassword != null

android {
    namespace = "ragini.mobile"
    compileSdk = 35

    defaultConfig {
        // "in" is a Kotlin keyword, so the code lives in the package
        // ragini.mobile while the installed app keeps this id.
        applicationId = "in.ragini.mobile"
        minSdk = 24
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
    }

    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                storeFile = file(keystoreFile!!)
                storePassword = keystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName(if (hasReleaseKey) "release" else "debug")
        }
    }

    // One APK per CPU type (the Tailscale library is large), plus one for all.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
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

kotlin {
    jvmToolchain(17)
}

// Packages native/server-config.json — shared with the iOS app — as an asset.
abstract class CopyServerConfig : DefaultTask() {
    @get:InputFile
    abstract val configFile: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun copy() {
        val target = outputDir.get().file("server-config.json").asFile
        configFile.get().asFile.copyTo(target, overwrite = true)
    }
}

androidComponents {
    onVariants { variant ->
        val name = variant.name.replaceFirstChar { it.uppercase() }
        val copyServerConfig = tasks.register<CopyServerConfig>("copy${name}ServerConfig") {
            configFile.set(rootProject.layout.projectDirectory.file("../server-config.json"))
        }
        variant.sources.assets?.addGeneratedSourceDirectory(
            copyServerConfig,
            CopyServerConfig::outputDir,
        )
    }
}

dependencies {
    implementation(project(":core"))
    // The embedded Tailscale node. Not in the repo: native/tailnet/build.sh
    // android builds it, and CI does so before running Gradle.
    implementation(files("libs/tailnet.aar"))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.foundation)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.security.crypto)
    implementation(libs.kotlinx.coroutines.android)
}
