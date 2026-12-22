plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.yanis.arc"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.yanis.arc"
        minSdk = 29
        // Galaxy Z Fold 5 : arm64 seulement. Les trois autres architectures pesaient 44 Mo pour rien.
        ndk { abiFilters += "arm64-v8a" }
        targetSdk = 34
        // v58+ — LE NUMÉRO DE VERSION MONTE À CHAQUE COMPILATION.
        // Sans ça, Android refuse la mise à jour et impose de désinstaller
        // (donc de tout reparamétrer). Base 10 000 + run_number : toujours croissant.
        val runNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull()
        versionCode = if (runNumber != null) 11_000 + runNumber else 95
        versionName = if (runNumber != null) "95.$runNumber-yanis" else "95-yanis"
    }

    // v58 — SIGNATURE FIXE.
    // Avant, chaque compilation était signée par la clé de débogage du runner
    // GitHub, qui change à chaque exécution : Android voyait une « autre »
    // application et refusait de mettre à jour. La clé est maintenant dans le
    // dépôt (keystore/yanis-signing.p12) : toutes les versions partagent la même
    // signature, donc l'installation se fait PAR-DESSUS la précédente et les
    // réglages sont conservés.
    signingConfigs {
        create("yanis") {
            storeFile = rootProject.file("keystore/yanis-signing.p12")
            storePassword = (System.getenv("YANIS_KEYSTORE_PASSWORD") ?: error("YANIS_KEYSTORE_PASSWORD absent : la clé de signature se règle dans les Secrets GitHub"))
            keyAlias = "yanis"
            keyPassword = (System.getenv("YANIS_KEYSTORE_PASSWORD") ?: error("YANIS_KEYSTORE_PASSWORD absent : la clé de signature se règle dans les Secrets GitHub"))
            storeType = "PKCS12"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("yanis")
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("yanis")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        // v15 : nécessaire pour BuildConfig.VERSION_NAME (affiché à l'écran)
        buildConfig = true
    }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }
    packaging {
        resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" }
        // Code compressé dans l'APK : téléchargement plus court.
        dex { useLegacyPackaging = true }
    }
}

dependencies {
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    // Réalité augmentée (hologramme posé dans la pièce) : ARCore, gratuit
    implementation("com.google.ar:core:1.44.0")
    implementation("com.google.android.gms:play-services-location:21.3.0")
    // Lecture de texte sur une photo, dans le téléphone (hors ligne, sans clé ni compte).
    implementation("com.google.mlkit:text-recognition:16.0.1")
    // Lecture de codes-barres et QR dans le téléphone (hors ligne).
    implementation("com.google.mlkit:barcode-scanning:17.3.0")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    implementation("androidx.activity:activity-compose:1.9.1")
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    // Fold / posture
    implementation("androidx.window:window:1.3.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.4")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
