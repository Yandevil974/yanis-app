plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val runNumber = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toIntOrNull() ?: 1
val password = System.getenv("YANIS_KEYSTORE_PASSWORD") ?: error("YANIS_KEYSTORE_PASSWORD absent : la clé de signature se règle dans les Secrets GitHub")

android {
    namespace = "app.yanis.creation"
    compileSdk = 34

    signingConfigs {
        create("yanis") {
            storeFile = rootProject.file("keystore/yanis-signing.p12")
            storeType = "PKCS12"
            storePassword = password
            keyAlias = "yanis"
            keyPassword = password
        }
    }

    defaultConfig {
        // Identifiant tiré du nom du dossier : à ne plus changer une fois l'appli installée.
        applicationId = "app.yanis." + projectDir.name
        minSdk = 29
        targetSdk = 34
        versionCode = runNumber
        versionName = "1.$runNumber"
    }

    buildTypes {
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
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-ktx:1.9.0")
    implementation("androidx.webkit:webkit:1.11.0")
}
