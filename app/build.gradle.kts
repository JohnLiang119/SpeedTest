plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.johnliang119.speedtest"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.johnliang119.speedtest"
        // 小米電視（Android 9 / API 28、armeabi-v7a）也要能安裝：純 Kotlin、不帶 .so、不做 ABI split
        minSdk = 24
        targetSdk = 36
        // 版號只放這裡；請用 scripts/bump-version.sh <版號> 修改（versionCode 會自動 +1）
        versionCode = 1
        versionName = "1.0.0"
    }

    // 比照 AVD：keystore 與密碼放在倉庫內，debug 與 release 都用同一把簽章，
    // 使用者才能以新版 APK 覆蓋安裝。憑證 SHA-256 記在 .github/workflows/release.yml。
    signingConfigs {
        create("release") {
            storeFile = file("release.keystore")
            storePassword = "speedtest123"
            keyAlias = "speedtest"
            keyPassword = "speedtest123"
            enableV1Signing = true
            enableV2Signing = true
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("release")
        }
        release {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        // 雲端編譯不因 lint 警告中斷；問題以單元測試把關
        abortOnError = false
        checkReleaseBuilds = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.appcompat:appcompat:1.7.1")
    testImplementation("junit:junit:4.13.2")
}
