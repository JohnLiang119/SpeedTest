plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.johnliang119.speedtest"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.johnliang119.speedtest"
        // 小米電視為 Android 9（API 28），minSdk 24 涵蓋之
        minSdk = 24
        targetSdk = 36
        // 版號只放這裡；請用 scripts/bump-version.sh 修改（會同時把 versionCode +1）
        versionCode = 1
        versionName = "1.0.0"
    }

    // 比照 AVD：keystore 與密碼放在倉庫內，debug 與 release 都用同一把簽，
    // 讓之後每一版都能覆蓋安裝。憑證 SHA-256 由 release.yml 驗證。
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
        getByName("debug") {
            signingConfig = signingConfigs.getByName("release")
        }
        getByName("release") {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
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
        // 雲端編譯不因 lint 警告中斷（例如 targetSdk 提示）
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
    implementation("com.google.android.material:material:1.13.0")
    testImplementation("junit:junit:4.13.2")
}
