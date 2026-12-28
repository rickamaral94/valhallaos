plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "org.valhallaos.launcher"
    // Odin 2 Portal ships Android 13 and the Valhalla OS base is a LineageOS
    // fork; compile/target 35 keeps the skeleton current while minSdk 29
    // stays installable on stock for side-by-side testing as a normal app.
    compileSdk = 35

    defaultConfig {
        applicationId = "org.valhallaos.launcher"
        minSdk = 29
        targetSdk = 35
        versionCode = 27
        versionName = "0.20.0"
    }

    buildTypes {
        release {
            // Less code in memory; exercised on the Odin in 0.11.0.
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
    // LightsGalleryTest talks to the real Ponte.
    sourceSets["test"].java.srcDir("../../ponte/src")
    testOptions {
        unitTests.isIncludeAndroidResources = true // Robolectric (GamepadNavigationTest)
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    debugImplementation(libs.androidx.compose.ui.tooling.preview)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
}
