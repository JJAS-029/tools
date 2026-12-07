plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.jjas.tools.wear"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        // Same applicationId as the phone app: Wear OS Data Layer only connects
        // apps with the same package name and signature.
        applicationId = "com.jjas.tools.phone"
        minSdk = 30
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        // R8 in debug too: drops the ~2,000 unused Material icons (74 MB -> a few MB),
        // so installing over Wi-Fi takes seconds.
        debug {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
    useLibrary("wear-sdk") // Wear Widgets
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.wear.compose.material3)
    implementation(libs.androidx.wear.compose.foundation)
    implementation(libs.androidx.wear.compose.navigation)
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    implementation("com.google.android.gms:play-services-location:21.3.0")
    // Bike rides with real km from the phone (Samsung Health → Health Connect → Data Layer)
    implementation("com.google.android.gms:play-services-wearable:19.0.0")
    implementation("androidx.health:health-services-client:1.1.0-alpha05")
    implementation("com.google.guava:guava:33.3.1-android") // ListenableFuture (Health Services)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-guava:1.9.0") // .await() on those futures
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0") // pause work with the screen off
    // Wear Widgets (Wear OS 7: small 2x1 / large 2x2 cards, several per page on Galaxy).
    implementation("androidx.glance.wear:wear:1.0.0-alpha19")
    implementation("androidx.glance.wear:wear-core:1.0.0-alpha19")
    implementation("androidx.compose.remote:remote-creation-compose:1.0.0-alpha20")
    implementation("androidx.compose.remote:remote-creation:1.0.0-alpha20")
    implementation("androidx.compose.remote:remote-creation-core:1.0.0-alpha20")
    implementation("androidx.compose.remote:remote-core:1.0.0-alpha20")
    implementation("androidx.wear.compose.remote:remote-material3:1.0.0-alpha12")
    implementation("androidx.wear.watchface:watchface-complications-data-source-ktx:1.3.0") // complications
    implementation("androidx.wear.tiles:tiles:1.6.2") // tiles: Koala, Agentes, Bici
    implementation("androidx.wear.protolayout:protolayout:1.4.2")
    implementation("androidx.wear:wear-input:1.2.0") // keyboard / voice to type the PC address
    implementation("com.google.zxing:core:3.5.3") // QR made on the watch (no network)
    testImplementation(libs.junit)
    testImplementation("org.json:json:20240303") // real org.json for DeskCalc tests
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.wear.compose.ui.tooling)
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    compilerOptions {
        freeCompilerArgs.add("-opt-in=androidx.compose.remote.creation.compose.ExperimentalRemoteCreationComposeApi")
    }
}
