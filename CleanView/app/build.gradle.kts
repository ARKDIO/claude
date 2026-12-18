plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// 버전은 version.json 한 곳에서 관리 (앱 내 업데이트가 이 파일을 읽어 비교함)
@Suppress("UNCHECKED_CAST")
val ver = groovy.json.JsonSlurper().parse(rootProject.file("version.json")) as Map<String, Any>

android {
    namespace = "com.personal.cleanview"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.personal.cleanview"
        minSdk = 26
        targetSdk = 34
        versionCode = (ver["versionCode"] as Number).toInt()
        versionName = ver["versionName"] as String
    }

    // 같은 키로 서명해야 기존 앱 위에 업데이트 설치가 됨.
    // keystore/debug.keystore 가 있으면 그 키를 쓰고(저장소에는 올리지 않음), 없으면 기본 디버그 키 사용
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

    buildTypes {
        release {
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
