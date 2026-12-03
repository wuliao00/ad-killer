plugins { id("com.android.application") }

android {
    namespace = "io.github.adkiller"
    compileSdk = 35
    defaultConfig {
        applicationId = "io.github.adkiller"
        minSdk = 26
        targetSdk = 35
        testInstrumentationRunner = "io.github.adkiller.UiSmokeInstrumentation"
        versionCode = 5
        versionName = "0.5.0-beta.1"
    }
    buildFeatures { aidl = true }
    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint { abortOnError = true }
}

dependencies {
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
