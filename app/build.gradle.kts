plugins {
    alias(libs.plugins.android.application)
}

// Firma automatica, solo quando l'APK lo compila GitHub (.github/workflows/apk.yml):
// il keystore arriva dai "segreti" del repository. Sul PC queste variabili non ci sono
// e si firma come sempre con Build → Generate Signed App Bundle or APK.
val keystoreGitHub: String? = System.getenv("B2P_KEYSTORE")

android {
    namespace = "it.biliardo2p.camera"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "it.biliardo2p.camera"
        minSdk = 24
        targetSdk = 37
        versionCode = 261400   // calendar versioning: AA×10000 + major×100 + minor (vedi README)
        versionName = "26.14.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (keystoreGitHub != null) {
            create("github") {
                storeFile = file(keystoreGitHub)
                storePassword = System.getenv("B2P_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("B2P_KEY_ALIAS")
                keyPassword = System.getenv("B2P_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            if (keystoreGitHub != null) signingConfig = signingConfigs.getByName("github")
            // Ottimizzazione (R8) spenta: con lei accesa l'APK release si chiudeva subito all'avvio (10/11/2026).
            // La libreria RootEncoder usa classi caricate "per nome" che l'ottimizzatore toglie o rinomina.
            optimization {
                enable = false
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.core.ktx)
    implementation(libs.material)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    implementation("com.github.pedroSG94.RootEncoder:library:2.8.1")
}