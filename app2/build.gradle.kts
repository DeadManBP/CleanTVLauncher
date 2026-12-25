plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val ciVersionCode = System.getenv("CLEANTV_VERSION_CODE")?.toIntOrNull()
val ciVersionName = System.getenv("CLEANTV_VERSION_NAME")?.takeIf { it.isNotBlank() }

android {
    namespace = "ca.cleantvlauncher"
    compileSdk = 34

    defaultConfig {
        applicationId = "ca.cleantvlauncher2"
        minSdk = 21
        targetSdk = 34
        versionCode = ciVersionCode ?: 10
        versionName = ciVersionName ?: "2.1"
    }

    signingConfigs {
        create("stable") {
            // Supplied only by GitHub Actions secrets. Never commit the keystore.
            val storeFilePath = System.getenv("CLEANTV_KEYSTORE_FILE")
            if (!storeFilePath.isNullOrBlank()) {
                storeFile = file(storeFilePath)
            }
            storePassword = System.getenv("CLEANTV_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("CLEANTV_KEY_ALIAS")
            keyPassword = System.getenv("CLEANTV_KEY_PASSWORD")
        }
    }

    buildTypes {
        debug {
            // CI assigns the permanent signing key; local builds retain the
            // standard Android debug key until the permanent key is configured.
            if (!System.getenv("CLEANTV_KEYSTORE_FILE").isNullOrBlank()) {
                signingConfig = signingConfigs.getByName("stable")
            }
            applicationIdSuffix = ".dev"
            versionNameSuffix = "-dev"
        }
        release {
            // Release APK uses the same permanent key as the development APK,
            // but keeps the clean package ID (without the .dev suffix).
            if (!System.getenv("CLEANTV_KEYSTORE_FILE").isNullOrBlank()) {
                signingConfig = signingConfigs.getByName("stable")
            }
            isMinifyEnabled = false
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

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
