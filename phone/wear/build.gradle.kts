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
    implementation("androidx.health:health-services-client:1.1.0-alpha05")
    implementation("com.google.guava:guava:33.3.1-android") // ListenableFuture (Health Services)
    implementation("androidx.wear.tiles:tiles:1.6.2") // tiles: Koala, Agentes, Bici
    implementation("androidx.wear.protolayout:protolayout:1.4.2")
    implementation("androidx.wear:wear-input:1.2.0") // keyboard / voice to type the PC address
    testImplementation(libs.junit)
    testImplementation("org.json:json:20240303") // real org.json for DeskCalc tests
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.wear.compose.ui.tooling)
}
