plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val runNumber = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toIntOrNull() ?: 1

android {
    namespace = "com.yanis.handisport"
    compileSdk = 34

    signingConfigs {
        create("yanis") {
            storeFile = rootProject.file("keystore/yanis-signing.p12")
            storeType = "PKCS12"
            storePassword = (System.getenv("YANIS_KEYSTORE_PASSWORD") ?: error("YANIS_KEYSTORE_PASSWORD absent : la clé de signature se règle dans les Secrets GitHub"))
            keyAlias = "yanis"
            keyPassword = (System.getenv("YANIS_KEYSTORE_PASSWORD") ?: error("YANIS_KEYSTORE_PASSWORD absent : la clé de signature se règle dans les Secrets GitHub"))
        }
    }

    defaultConfig {
        applicationId = "com.yanis.handisport"
        minSdk = 29
        targetSdk = 34
        versionCode = 11_000 + runNumber
        versionName = "1.$runNumber-handisport"
        vectorDrawables.useSupportLibrary = true
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("yanis")
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("yanis")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}")
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-ktx:1.9.0")
    implementation("androidx.webkit:webkit:1.11.0")
}
