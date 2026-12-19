import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Release signing. keystore.properties in the repo root (gitignored) picks a real key.
// Without it the release APK is signed with the debug key, so it installs over the debug copy, and the build warns.
val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.isFile) keystorePropsFile.inputStream().use { load(it) }
}
val hasReleaseKey = keystorePropsFile.isFile

android {
    namespace = "com.markfoundry.shelf"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.markfoundry.shelf"
        // 30 = Android 11: WindowInsets.Type and setDecorFitsSystemWindows.
        minSdk = 30
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }

    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                fun prop(name: String) = keystoreProps.getProperty(name)?.takeIf { it.isNotBlank() }
                    ?: throw GradleException("keystore.properties is missing '$name'")
                val path = prop("storeFile").let { if (it.startsWith("~/")) System.getProperty("user.home") + it.drop(1) else it }
                storeFile = rootProject.file(path).also {
                    if (!it.isFile) throw GradleException("keystore.properties: storeFile $it does not exist")
                }
                storePassword = prop("storePassword")
                keyAlias = prop("keyAlias")
                keyPassword = prop("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName(if (hasReleaseKey) "release" else "debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // No network code, so keep the APK free of extras too.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
        // Tests read the shipped grouping table, the manifest and gradle.properties directly.
        unitTests.all { it.inputs.dir("src/main/assets").withPropertyName("shippedAssets") }
        unitTests.all { it.inputs.file("src/main/AndroidManifest.xml").withPropertyName("manifest") }
        unitTests.all { it.inputs.file(rootProject.file("gradle.properties")).withPropertyName("gradleProperties") }
    }
}

if (!hasReleaseKey) {
    val warning = """
        |
        |*** WARNING: no keystore.properties, so this release build is signed with the DEBUG key. Local use only. ***
        |""".trimMargin()
    tasks.matching { it.name == "assembleRelease" }.configureEach {
        doLast { logger.warn(warning) }
    }
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
    }
}

// No runtime dependencies beyond the Kotlin stdlib.
dependencies {
    testImplementation("junit:junit:4.13.2")
}
