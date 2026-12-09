plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.example.lessons"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.example.lessons"
        minSdk = 26
        targetSdk = 34
        versionCode = 5
        versionName = "5.0"
    }
    signingConfigs {
        getByName("debug") {
            storeFile = rootProject.file("lessons.keystore")
            storePassword = "lessons123"
            keyAlias = "lessons"
            keyPassword = "lessons123"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
