plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.lowtls.aitodrive"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.lowtls.aitodrive"
        minSdk = 23
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }
}
