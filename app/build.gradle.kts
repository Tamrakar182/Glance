import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

// Release signing comes from keystore.properties here, or from the environment on GitHub. See docs/RELEASING.md.
// With neither, the release build still works and is left unsigned.
val signing = Properties().apply {
    val text = providers.fileContents(rootProject.layout.projectDirectory.file("keystore.properties")).asText.orNull
    if (text != null) load(text.reader())
}
fun signing(key: String, variable: String): String? =
    signing.getProperty(key) ?: providers.environmentVariable(variable).orNull?.ifEmpty { null }
val keystore = signing("storeFile", "GLANCE_KEYSTORE")

android {
    namespace = "com.manjul.glance"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.manjul.glance"
        manifestPlaceholders["label"] = "Glance"
        minSdk = 29
        targetSdk = 37
        versionCode = 5
        versionName = "0.3.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (keystore != null) create("release") {
            storeFile = rootProject.file(keystore)
            storePassword = signing("storePassword", "GLANCE_KEYSTORE_PASSWORD")
            keyAlias = signing("keyAlias", "GLANCE_KEY_ALIAS")
            keyPassword = signing("keyPassword", "GLANCE_KEY_PASSWORD")
        }
    }

    buildTypes {
        debug {
            // A separate app, so that development never touches the settings of the real one.
            applicationIdSuffix = ".debug"
            manifestPlaceholders["label"] = "Glance Debug"
        }
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    buildFeatures {
        buildConfig = true
    }

    // Uncompressed so the typeface is memory-mapped instead of inflated at startup.
    androidResources {
        noCompress += "ttf"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

tasks.withType<Test>().configureEach {
    maxParallelForks = (Runtime.getRuntime().availableProcessors() / 3).coerceAtLeast(1)
}

dependencies {
    testImplementation(libs.junit)
    testImplementation(libs.json)
    androidTestImplementation(libs.test.runner)
    androidTestImplementation(libs.test.ext.junit)
}
