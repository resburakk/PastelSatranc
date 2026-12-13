plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.pastelsatranc.oyun"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.pastelsatranc.oyun"
        minSdk = 33          // Android 13 ve üzeri
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Kişisel kurulum için: release APK hata ayıklama anahtarıyla imzalanır,
            // böylece doğrudan telefona yüklenebilir.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

// Uygulamada ek kütüphane yok. Yalnızca testler için JUnit.
dependencies {
    testImplementation("junit:junit:4.13.2")
}
