plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "ir.behnamghafari.developerkeyboard"
    compileSdk = 35

    defaultConfig {
        applicationId = "ir.behnamghafari.developerkeyboard"
        minSdk = 29
        targetSdk = 35
        versionCode = 20
        versionName = "1.1.11"
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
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
    testImplementation("junit:junit:4.13.2")
}
