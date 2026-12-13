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
        versionCode = 11
        versionName = "1.1.2"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    kotlinOptions {
        jvmTarget = "17"
    }
    testImplementation("junit:junit:4.13.2")
}
