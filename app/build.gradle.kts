plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.arkdio.scrolltop"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.arkdio.scrolltop"
        minSdk = 30
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
    }

    // 개인용 앱이라 빌드마다 서명이 바뀌지 않도록 저장소에 있는 키로 서명합니다.
    // (서명이 같아야 기존 앱 위에 덮어 설치할 수 있어요.)
    signingConfigs {
        create("shared") {
            storeFile = file("signing/scrolltop.jks")
            storePassword = "scrolltop"
            keyAlias = "scrolltop"
            keyPassword = "scrolltop"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("shared")
        }
        debug {
            signingConfig = signingConfigs.getByName("shared")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}
