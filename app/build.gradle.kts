plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.pastelsatranc.oyun"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.pastelsatranc.oyun"
        minSdk = 33          // Android 13 ve üzeri
        targetSdk = 36          // Google Play: yeni uygulamalar Android 16 (API 36) hedeflemeli
        // Play her yüklemede daha büyük bir sürüm kodu ister: GitHub derlemesi bunu otomatik artırır.
        versionCode = System.getenv("VERSION_CODE")?.toIntOrNull() ?: 1
        versionName = "1.0"
    }

    // Google Play yükleme anahtarı (GitHub Secrets'tan gelir: KEYSTORE_B64, KEYSTORE_PASSWORD).
    val uploadStore = System.getenv("UPLOAD_KEYSTORE_FILE")
    val playUpload = project.hasProperty("playUpload") && uploadStore != null
    signingConfigs {
        if (playUpload) {
            create("upload") {
                storeFile = file(uploadStore!!)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = "upload"
                keyPassword = System.getenv("KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Play'e gidecek .aab yükleme anahtarıyla imzalanır.
            // Telefona kurulan APK ise eskisi gibi hata ayıklama anahtarıyla imzalanır,
            // böylece mevcut kurulumun üstüne güncellenebilir.
            signingConfig = if (playUpload) signingConfigs.getByName("upload")
                            else signingConfigs.getByName("debug")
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
