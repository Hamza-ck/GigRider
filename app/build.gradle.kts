plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val supabaseUrl = (project.findProperty("SUPABASE_URL") as String? ?: System.getenv("SUPABASE_URL") ?: "")
    .trim()
    .replace("\"", "\\\"")
val supabaseAnonKey = (project.findProperty("SUPABASE_ANON_KEY") as String? ?: System.getenv("SUPABASE_ANON_KEY") ?: "")
    .trim()
    .replace("\"", "\\\"")
val cartoApiKey = (project.findProperty("CARTO_API_KEY") as String? ?: System.getenv("CARTO_API_KEY") ?: "")
    .trim()
    .replace("\"", "\\\"")

android {
    namespace = "com.example.riderqueue"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.example.riderqueue"
        minSdk = 26
        targetSdk = 34
        versionCode = 2
        versionName = "2.0"

        buildConfigField("String", "SUPABASE_URL", "\"$supabaseUrl\"")
        buildConfigField("String", "SUPABASE_ANON_KEY", "\"$supabaseAnonKey\"")
        buildConfigField("String", "CARTO_API_KEY", "\"$cartoApiKey\"")
    }

    buildTypes {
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
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-ktx:1.9.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    implementation("androidx.webkit:webkit:1.11.0")

    implementation("com.google.android.gms:play-services-location:21.3.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
}
