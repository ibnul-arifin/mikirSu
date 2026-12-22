import java.io.FileInputStream
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Di Gradle Kotlin DSL, "java" di top-level script sudah dipakai sebagai akses ke
// ekstensi Java plugin, jadi "java.util.Properties()" malah mencari ".util" di
// ekstensi itu (gagal). Pakai import eksplisit lalu nama pendek, bukan "java.xxx".
val mikirKs = Properties().apply {
    load(FileInputStream(rootProject.file("app/keystore/keystore.properties")))
}

android {
    namespace = "id.mikirsu.manager"
    compileSdk = 35
    defaultConfig {
        applicationId = "id.mikirsu.manager"
        minSdk = 26
        targetSdk = 35
        versionCode = 4
        versionName = "1.0.3"
        ndk { abiFilters += listOf("arm64-v8a") }
    }
    signingConfigs {
        create("mikir") {
            storeFile = rootProject.file("app/" + mikirKs.getProperty("storeFile").removePrefix("app/"))
            storePassword = mikirKs.getProperty("storePassword")
            keyAlias = mikirKs.getProperty("keyAlias")
            keyPassword = mikirKs.getProperty("keyPassword")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Kunci ini mengikat mikirSU ke modul kernel yang dibangun khusus untuknya (lihat app/keystore/README.md)
            signingConfig = signingConfigs.getByName("mikir")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
    // libksud.so / libmagiskboot.so harus diekstrak agar bisa dieksekusi lewat su
    packaging { jniLibs { useLegacyPackaging = true } }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
}
