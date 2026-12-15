plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.bharatapplabs.petbar"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.bharatapplabs.petbar"
        minSdk = 26
        targetSdk = 34
        versionCode = 4
        versionName = "2.1.0"
    }

    signingConfigs {
        getByName("debug") {
            storeFile = file("petbar-debug.p12")
            storePassword = "petbar123"
            keyAlias = "petbar"
            keyPassword = "petbar123"
        }
        create("release") {
            storeFile = file("petbar-debug.p12")
            storePassword = "petbar123"
            keyAlias = "petbar"
            keyPassword = "petbar123"
        }
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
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

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
}
