plugins {
    id("com.android.application")
}

android {
    namespace = "com.example.pjm_match"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.pjm_match"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Adres serwera ustawiasz w gradle.properties: pjmatch.apiDomain i pjmatch.apiProtocol.
        val apiDomain = (project.findProperty("pjmatch.apiDomain") as String?)?.trim()?.trimEnd('/')
            ?.takeIf { it.isNotEmpty() } ?: "10.0.2.2:8080"
        val apiProtocol = (project.findProperty("pjmatch.apiProtocol") as String?)?.trim()
            ?.takeIf { it.isNotEmpty() } ?: "http"
        buildConfigField("String", "API_DOMAIN", "\"$apiDomain\"")
        buildConfigField("String", "API_BASE_URL", "\"$apiProtocol://$apiDomain/api/v1\"")

        // Gdzie liczą modele MediaPipe tłumacza: gpu albo cpu dla każdego (pose, dłonie, twarz).
        // Np. ./gradlew installDebug -Ppjmatch.mediapipeDelegates=pose:cpu,hands:gpu,face:cpu
        val mediapipeDelegates = (project.findProperty("pjmatch.mediapipeDelegates") as String?)?.trim()
            ?.takeIf { it.isNotEmpty() } ?: "pose:gpu,hands:gpu,face:gpu"
        buildConfigField("String", "MEDIAPIPE_DELEGATES", "\"$mediapipeDelegates\"")
    }

    buildFeatures {
        buildConfig = true
    }

    packaging {
        jniLibs {
            useLegacyPackaging = false
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")

    val cameraxVersion = "1.4.1"
    implementation("androidx.camera:camera-core:$cameraxVersion")
    implementation("androidx.camera:camera-camera2:$cameraxVersion")
    implementation("androidx.camera:camera-lifecycle:$cameraxVersion")
    implementation("androidx.camera:camera-view:$cameraxVersion")
    implementation("androidx.concurrent:concurrent-futures-ktx:1.2.0")

    implementation("com.google.mediapipe:tasks-vision:0.10.20")
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.20.0")

    testImplementation("junit:junit:4.13.2")

    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:core-ktx:1.6.1")
    androidTestImplementation("androidx.test.ext:junit-ktx:1.2.1")
}

