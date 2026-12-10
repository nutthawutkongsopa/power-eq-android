plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.powereq.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.powereq.app"
        minSdk = 28
        targetSdk = 36
        versionCode = 4
        versionName = "1.2.1"
    }

    // Release key lives outside the repo: POWEREQ_* in ~/.gradle/gradle.properties. Without it the
    // release build falls back to the debug key (fine locally, but phones won't accept it as an update).
    val prop = { name: String -> providers.gradleProperty(name).orNull }
    signingConfigs {
        if (prop("POWEREQ_STORE_FILE") != null) create("release") {
            storeFile = file(prop("POWEREQ_STORE_FILE")!!)
            storePassword = prop("POWEREQ_STORE_PASSWORD")
            keyAlias = prop("POWEREQ_KEY_ALIAS")
            keyPassword = prop("POWEREQ_KEY_PASSWORD")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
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
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    val bom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(bom)
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    testImplementation("junit:junit:4.13.2")
}
