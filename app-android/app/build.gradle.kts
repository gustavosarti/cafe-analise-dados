import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Chave de assinatura fixa: no GitHub Actions vem das variáveis de ambiente (secrets);
// no computador, de keystore.properties na raiz do projeto (fora do Git).
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val releaseStoreFile: String? = System.getenv("KEYSTORE_FILE") ?: keystoreProps.getProperty("storeFile")

android {
    namespace = "br.com.cafeanalise"
    compileSdk = 35

    defaultConfig {
        applicationId = "br.com.cafeanalise"
        minSdk = 24
        targetSdk = 35
        // O GitHub Actions passa VERSION_CODE/VERSION_NAME a cada compilação (sempre crescentes).
        versionCode = (System.getenv("VERSION_CODE") ?: "11").toInt()
        versionName = System.getenv("VERSION_NAME") ?: "1.11"
        // Onde o app procura versão nova: main (oficial) ou o arquivo do ramo teste (APK de teste).
        val versaoUrl = System.getenv("VERSAO_URL")
            ?: "https://raw.githubusercontent.com/gustavosarti/cafe-analise-dados/main/docs/versao.json"
        buildConfigField("String", "VERSAO_URL", "\"$versaoUrl\"")
    }

    signingConfigs {
        create("release") {
            if (releaseStoreFile != null) {
                storeFile = rootProject.file(releaseStoreFile)
                storePassword = System.getenv("KEYSTORE_PASSWORD") ?: keystoreProps.getProperty("storePassword")
                keyAlias = System.getenv("KEY_ALIAS") ?: keystoreProps.getProperty("keyAlias") ?: "cafeanalise"
                keyPassword = System.getenv("KEY_PASSWORD") ?: System.getenv("KEYSTORE_PASSWORD")
                    ?: keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Com a chave fixa (GitHub ou keystore.properties) as atualizações instalam por cima.
            // Sem ela, cai na chave de debug só para testes locais.
            signingConfig = if (releaseStoreFile != null) signingConfigs.getByName("release")
            else signingConfigs.getByName("debug")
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
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
}
