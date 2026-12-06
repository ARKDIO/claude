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

    // 서명 키는 저장소에 두지 않고, 빌드할 때 환경 변수(GitHub Secrets)로만 받습니다.
    // 값이 없으면 설치 테스트만 가능한 임시(디버그) 서명으로 빌드합니다.
    val keystorePath = System.getenv("SIGNING_KEYSTORE_FILE")
    val keystorePassword = System.getenv("SIGNING_PASSWORD")
    val hasPersonalKey = !keystorePath.isNullOrBlank() &&
        !keystorePassword.isNullOrBlank() && file(keystorePath).exists()

    signingConfigs {
        if (hasPersonalKey) {
            create("personal") {
                storeFile = file(keystorePath!!)
                storePassword = keystorePassword
                keyAlias = "scrolltop"
                keyPassword = keystorePassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName(if (hasPersonalKey) "personal" else "debug")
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
