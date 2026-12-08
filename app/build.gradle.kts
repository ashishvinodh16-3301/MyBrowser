plugins {
    id("com.android.application")
}
android {
    namespace = "com.example.mybrowser"
    compileSdk = 37
    defaultConfig {
        applicationId = "com.example.mybrowser"
        minSdk = 29
        targetSdk = 34
        versionCode = 3
        versionName = "0.3"
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }
    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    lint {
        checkReleaseBuilds = false
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
dependencies {
    implementation("androidx.activity:activity-ktx:1.9.2")
    implementation("androidx.fragment:fragment:1.8.5")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
    implementation("org.mozilla.geckoview:geckoview:161.0.20261130185826")
}
