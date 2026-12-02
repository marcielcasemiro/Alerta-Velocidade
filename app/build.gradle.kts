plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// A chave de assinatura não fica no repositório: vem dos Secrets do GitHub
// (KEYSTORE_BASE64 e KEYSTORE_PASSWORD), decodificada pelo workflow.
val keystorePassword: String? = System.getenv("KEYSTORE_PASSWORD")?.trim()

android {
    namespace = "com.marciel.alertavelocidade"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.marciel.alertavelocidade"
        minSdk = 26
        targetSdk = 35
        versionCode = 7
        versionName = "1.6"
    }

    // Chave própria do app (fixa): permite instalar versões novas por cima.
    signingConfigs {
        create("release") {
            storeFile = file("release.keystore")
            storePassword = keystorePassword
            keyAlias = "alertavelocidade"
            keyPassword = keystorePassword
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    // Necessário para o aviso aparecer na tela do carro (Android Auto).
    implementation("androidx.core:core-ktx:1.13.1")
    // Tela do app no multimídia do carro.
    implementation("androidx.car.app:app:1.4.0")
    implementation("androidx.lifecycle:lifecycle-common:2.6.2")
}
