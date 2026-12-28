plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.tulpar.asistan"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.tulpar.asistan"
        minSdk = 26
        targetSdk = 35
        versionCode = 19
        versionName = "1.9"
    }
    signingConfigs {
        getByName("debug") {
            System.getenv("TULPAR_IMZA")?.let { storeFile = file(it) }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.19.0")
    implementation("net.java.dev.jna:jna:5.13.0@aar")
    implementation("com.alphacephei:vosk-android:0.3.47@aar")
}
