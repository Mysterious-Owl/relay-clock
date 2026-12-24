plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "dev.relay.clock"
    compileSdk = 37
    defaultConfig {
        applicationId = "dev.relay.clock"
        minSdk = 34
        targetSdk = 36
        versionCode = 3
        versionName = "0.3.0"
    }
    // The release key lives outside the project, in ~/.gradle/gradle.properties. Without it, a release
    // build uses the local debug key, which is fine for your own phone.
    val storePath = providers.gradleProperty("relayClockStoreFile").orNull
    if (storePath != null) signingConfigs.create("release") {
        storeFile = file(storePath)
        storePassword = providers.gradleProperty("relayClockStorePassword").get()
        keyAlias = "relay-clock"
        keyPassword = storePassword
    }
    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.08.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.core:core-ktx:1.19.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
