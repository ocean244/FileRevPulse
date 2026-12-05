plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.ocean244.filerevpulse"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.ocean244.filerevpulse"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0.0"
        buildConfigField("String", "GDRIVE_CLIENT_ID", "\"${project.findProperty("GDRIVE_CLIENT_ID") ?: ""}\"")
        buildConfigField("String", "ONEDRIVE_CLIENT_ID", "\"${project.findProperty("ONEDRIVE_CLIENT_ID") ?: ""}\"")
        buildConfigField("String", "DROPBOX_CLIENT_ID", "\"${project.findProperty("DROPBOX_CLIENT_ID") ?: ""}\"")
    }
    // The root checkout also contains the older AI Browser sources and resources.
    sourceSets.getByName("main") {
        java.setSrcDirs(listOf("src/main/java/com/ocean244/filerevpulse"))
        res.setSrcDirs(listOf("src/filerev/res"))
        assets.setSrcDirs(emptyList<String>())
    }
    buildTypes { release { isMinifyEnabled = false; proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro") } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }
}
dependencies {
    testImplementation("junit:junit:4.13.2")
    implementation("com.google.android.gms:play-services-auth:22.0.0")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    implementation("androidx.activity:activity-compose:1.9.1")
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
}
