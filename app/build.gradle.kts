import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

val signing = Properties().apply {
    val text = providers.fileContents(rootProject.layout.projectDirectory.file("keystore.properties")).asText.orNull
    if (text != null) load(text.reader())
}
fun signing(key: String, variable: String): String? =
    signing.getProperty(key) ?: providers.environmentVariable(variable).orNull?.ifEmpty { null }
val keystore = signing("storeFile", "GLANCE_KEYSTORE")

android {
    namespace = "np.com.manjultamrakar.glance"
    compileSdk = 37

    defaultConfig {
        applicationId = "np.com.manjultamrakar.glance"
        manifestPlaceholders["label"] = "Glance"
        minSdk = 29
        targetSdk = 37
        versionCode = 7
        versionName = "0.5.0"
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
