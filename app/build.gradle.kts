import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// release key lives OUTSIDE the repo: ~/.android-keys/owo-planner.properties
val keyProps = Properties().apply {
    val f = file(System.getProperty("user.home") + "/.android-keys/owo-planner.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
android {
    namespace = "com.owo.planner"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.owo.planner"
        minSdk = 29
        targetSdk = 34
        versionCode = 9
        versionName = "2.0"
    }
    signingConfigs {
        if (keyProps.containsKey("storeFile")) create("release") {
            storeFile = file(keyProps.getProperty("storeFile"))
            storePassword = keyProps.getProperty("storePassword")
            keyAlias = keyProps.getProperty("keyAlias")
            keyPassword = keyProps.getProperty("keyPassword")
        }
    }
    buildFeatures { buildConfig = true }
    buildTypes { release {
        isMinifyEnabled = false
        signingConfigs.findByName("release")?.let { signingConfig = it }
    }
    // test copy (com.owo.planner.test) sits beside the real app; only it accepts the OWO test hook
    debug { applicationIdSuffix = ".test"; versionNameSuffix = "-test" }
    // one-off helper: release-signed but debuggable, so app data can be restored with run-as
    create("restore") {
        initWith(getByName("release")); isDebuggable = true
        matchingFallbacks += listOf("release")
    } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
