plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val gdriveId = (project.findProperty("GDRIVE_CLIENT_ID") as? String ?: "").replace("\"", "\\\"")
val onedriveId = (project.findProperty("ONEDRIVE_CLIENT_ID") as? String ?: "").replace("\"", "\\\"")
val dropboxId = (project.findProperty("DROPBOX_CLIENT_ID") as? String ?: "").replace("\"", "\\\"")
val flavorSuffix = (project.findProperty("FLAVOR_SUFFIX") as? String ?: "").replace("\"", "\\\"")
val variantTitle = (project.findProperty("VARIANT_TITLE") as? String ?: "Core").replace("\"", "\\\"")

android {
    namespace = "com.ocean244.filerevpulse"
    compileSdk = 34

    defaultConfig {
        applicationId = if (flavorSuffix.isNotEmpty()) "com.ocean244.filerevpulse.$flavorSuffix" else "com.ocean244.filerevpulse"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0.0"

        resValue("string", "app_name", "FileRevPulse $variantTitle")
        buildConfigField("String", "VARIANT_TITLE", "\"$variantTitle\"")
        buildConfigField("String", "GDRIVE_CLIENT_ID", "\"$gdriveId\"")
        buildConfigField("String", "ONEDRIVE_CLIENT_ID", "\"$onedriveId\"")
        buildConfigField("String", "DROPBOX_CLIENT_ID", "\"$dropboxId\"")
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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
        buildConfig = true
        resValues = true
    }

    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation("androidx.browser:browser:1.8.0")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    implementation("androidx.activity:activity-compose:1.9.1")
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("com.google.android.gms:play-services-auth:21.2.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
}
