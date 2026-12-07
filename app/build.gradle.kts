plugins {
    id("com.android.application")
}
android {
    namespace = "com.example.mybrowser"
    compileSdk = 37
    defaultConfig {
        applicationId = "com.example.mybrowser"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "0.1"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
dependencies {
    implementation("androidx.activity:activity-ktx:1.9.2")
    implementation("org.mozilla.geckoview:geckoview:161.0.20261130185826")
}
