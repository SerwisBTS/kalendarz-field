plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "pl.bts.kalendarz"
    compileSdk = 34

    defaultConfig {
        applicationId = "pl.bts.kalendarz"
        minSdk = 23
        targetSdk = 34
        versionCode = 2
        versionName = "0.2"
    }

    signingConfigs {
        create("staly") {
            storeFile = file("kalendarz.keystore")
            storePassword = "kalendarz"
            keyAlias = "kalendarz"
            keyPassword = "kalendarz"
        }
    }

    buildTypes {
        getByName("debug") { signingConfig = signingConfigs.getByName("staly") }
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("staly")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
