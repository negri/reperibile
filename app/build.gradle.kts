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
        versionCode = 1
        versionName = "0.1.0"
    }

    signingConfigs {
        create("reperibile") {
            // In CI la chiave definitiva arriva dai segreti; altrimenti si usa la chiave di sviluppo del repository
            val keystorePath = System.getenv("REPERIBILE_KEYSTORE")
            if (keystorePath != null) {
                storeFile = file(keystorePath)
                storePassword = System.getenv("REPERIBILE_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("REPERIBILE_KEY_ALIAS")
                keyPassword = System.getenv("REPERIBILE_KEY_PASSWORD")
            } else {
                storeFile = rootProject.file("keystore/removed.jks")
                storePassword = "removed"
                keyAlias = "reperibile"
                keyPassword = "removed"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("reperibile")
        }
        debug {
            signingConfig = signingConfigs.getByName("reperibile")
        }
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
