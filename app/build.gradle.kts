import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Nuvem (Firebase): só liga se existir app/google-services.json (vem do Secret GOOGLE_SERVICES_JSON no GitHub).
if (file("google-services.json").exists()) apply(plugin = "com.google.gms.google-services")

// Versão vem da tag do GitHub (ex.: v1.2.3 -> -PappVersion=1.2.3)
val appVersion = (project.findProperty("appVersion") as String?) ?: "1.0.0"
fun versionCodeOf(v: String): Int {
    val p = v.split(".").map { s -> s.filter(Char::isDigit).toIntOrNull() ?: 0 } + listOf(0, 0, 0)
    return p[0] * 10000 + p[1] * 100 + p[2]
}

// Chave de assinatura: variáveis de ambiente (GitHub Actions) ou ~/.lume-launcher/keystore.properties (PC)
val ksProps = Properties().apply {
    val f = File(System.getProperty("user.home"), ".lume-launcher/keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun secret(env: String, key: String): String? = System.getenv(env) ?: ksProps.getProperty(key)

android {
    namespace = "com.lume.launcher"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.lume.launcher"
        minSdk = 26
        targetSdk = 36
        versionCode = versionCodeOf(appVersion)
        versionName = appVersion
        buildConfigField("String", "GITHUB_REPO", "\"Luiziano/lume-launcher\"")
        // Chave do Gemini embutida no APK: vem do Secret GEMINI_API_KEY (GitHub) ou de
        // geminiKey= em ~/.lume-launcher/keystore.properties (PC). Nunca fica no código.
        // Só os processadores de celulares de verdade (+ x86_64 do emulador): APK menor com o "ouvido" offline.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
        val geminiKey = (secret("GEMINI_API_KEY", "geminiKey") ?: "").trim()
        buildConfigField("String", "GEMINI_API_KEY", "\"$geminiKey\"")
        // Chaves extras (opcionais) das outras IAs, mesma ideia: Secret no GitHub ou o arquivo do PC.
        buildConfigField("String", "GROQ_API_KEY", "\"${(secret("GROQ_API_KEY", "groqKey") ?: "").trim()}\"")
        buildConfigField("String", "OPENROUTER_API_KEY", "\"${(secret("OPENROUTER_API_KEY", "openrouterKey") ?: "").trim()}\"")
        buildConfigField("String", "NVIDIA_API_KEY", "\"${(secret("NVIDIA_API_KEY", "nvidiaKey") ?: "").trim()}\"")
        buildConfigField("String", "MISTRAL_API_KEY", "\"${(secret("MISTRAL_API_KEY", "mistralKey") ?: "").trim()}\"")
        buildConfigField("String", "COHERE_API_KEY", "\"${(secret("COHERE_API_KEY", "cohereKey") ?: "").trim()}\"")
        buildConfigField("String", "CLOUDFLARE_API_TOKEN", "\"${(secret("CLOUDFLARE_API_TOKEN", "cloudflareToken") ?: "").trim()}\"")
        buildConfigField("String", "CLOUDFLARE_ACCOUNT_ID", "\"${(secret("CLOUDFLARE_ACCOUNT_ID", "cloudflareAccount") ?: "").trim()}\"")
    }

    signingConfigs {
        create("release") {
            val path = secret("LUME_KEYSTORE_PATH", "storeFile")
            if (path != null) {
                storeFile = file(path)
                storePassword = secret("LUME_KEYSTORE_PASSWORD", "storePassword")
                keyAlias = secret("LUME_KEY_ALIAS", "keyAlias")
                keyPassword = secret("LUME_KEY_PASSWORD", "keyPassword")
            }
        }
    }

    buildTypes {
        release {
            // R8 otimiza o Compose (animações bem mais fluidas) e deixa o APK menor.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("release")
        }
        debug {
            applicationIdSuffix = ".debug"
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
    val composeBom = platform("androidx.compose:compose-bom:2024.09.00")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("androidx.profileinstaller:profileinstaller:1.4.1") // pré-compila o Compose: menos travadas na 1ª vez
    implementation("io.coil-kt:coil-compose:2.7.0") // miniaturas da biblioteca de papéis de parede
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.8.1")
    // Nuvem: login com Google + banco Firestore (o "cérebro" da Lume)
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")
    implementation("androidx.credentials:credentials:1.3.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    // "Lume!": reconhecimento offline só do nome da Lume (Vosk, Apache 2.0)
    implementation("com.alphacephei:vosk-android:0.3.47@aar")
    implementation("net.java.dev.jna:jna:5.13.0@aar")
}
