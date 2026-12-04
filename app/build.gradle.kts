import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "io.github.negri.reperibile"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.negri.reperibile"
        // Android 16 o superiore: il telefono di riferimento ha Android 17
        minSdk = 36
        targetSdk = 36
        // In CI il codice di versione cresce a ogni build (numero dell'esecuzione), così
        // F-Droid vede ogni build di main come un aggiornamento
        versionCode = System.getenv("REPERIBILE_VERSION_CODE")?.toIntOrNull() ?: 1
        versionName = "0.1.0"
    }

    signingConfigs {
        // La chiave definitiva arriva dall'ambiente (in CI dai segreti), mai dal repository
        val keystorePath = System.getenv("REPERIBILE_KEYSTORE")
        if (!keystorePath.isNullOrBlank()) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("REPERIBILE_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("REPERIBILE_KEY_ALIAS") ?: "reperibile"
                // Nei keystore PKCS12 la password della chiave è quella del keystore
                keyPassword = System.getenv("REPERIBILE_KEY_PASSWORD") ?: storePassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Senza la chiave definitiva l'APK di release esce non firmato, e Android non lo installa
            signingConfig = signingConfigs.findByName("release")
        }
        // La build di debug usa la chiave di debug standard: non può aggiornare la release
    }

    lint {
        // Il lint completo si lancia a mano; non deve bloccare la build della release
        checkReleaseBuilds = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}
