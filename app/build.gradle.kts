plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.example.simplelauncher"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.example.simplelauncher"
        minSdk = 24
        targetSdk = 34
        versionCode = 7
        versionName = "3.1"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Подписываем release отладочным ключом: такой APK ставится на телефон без ошибок
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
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
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.viewpager2:viewpager2:1.1.0")
}
