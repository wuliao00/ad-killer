plugins { id("com.android.application") }
android {
    namespace = "io.github.adkiller.fixture"
    compileSdk = 35
    defaultConfig {
        applicationId = "io.github.adkiller.fixture"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "test-fixture"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint { abortOnError = true }
}
