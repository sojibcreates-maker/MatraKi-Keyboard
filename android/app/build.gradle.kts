plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.sojib.matraki"
    compileSdk = 34
    buildToolsVersion = "34.0.0"
    defaultConfig {
        applicationId = "com.sojib.matraki"
        minSdk = 24
        targetSdk = 34
        versionCode = 19
        versionName = "3.6.1"
    }
    // Release signing: values come from a gitignored keystore.properties file
    // (storeFile, storePassword, keyAlias, keyPassword) or environment variables
    // MATRAKI_STORE_FILE, MATRAKI_STORE_PASSWORD, MATRAKI_KEY_ALIAS, MATRAKI_KEY_PASSWORD.
    // Without them, the release build is left unsigned.
    val keyProps = java.util.Properties().apply {
        val f = rootProject.file("keystore.properties")
        if (f.exists()) f.inputStream().use { load(it) }
    }
    fun sig(prop: String, env: String): String? = keyProps.getProperty(prop) ?: System.getenv(env)
    val storePath = sig("storeFile", "MATRAKI_STORE_FILE")
    signingConfigs {
        if (storePath != null) {
            create("release") {
                storeFile = rootProject.file(storePath)
                storePassword = sig("storePassword", "MATRAKI_STORE_PASSWORD")
                keyAlias = sig("keyAlias", "MATRAKI_KEY_ALIAS")
                keyPassword = sig("keyPassword", "MATRAKI_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    testOptions { unitTests.isReturnDefaultValues = true }
}
dependencies {
    testImplementation("junit:junit:4.13.2")
}
