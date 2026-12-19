plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.personal.toptap"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.personal.toptap"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }

    // keystore/debug.keystore 가 있으면 그 키로 서명 (저장소에는 올리지 않음). 같은 키여야 덮어 설치가 됨
    val fixedKey = rootProject.file("keystore/debug.keystore")
    if (fixedKey.exists()) {
        signingConfigs {
            getByName("debug") {
                storeFile = fixedKey
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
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
