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
        // Só os processadores de celulares de verdade (+ x86_64 do emulador): APK menor com o "ouvido" offline.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
        // NENHUMA chave de IA vai no APK. O app fala com o "porteiro" da Lume (Worker na Cloudflare),
        // que guarda as chaves. No APK só vão o endereço do porteiro e o segredo do app, embaralhado.
        buildConfigField("String", "LUME_PROXY_URL", "\"${(secret("LUME_PROXY_URL", "proxyUrl") ?: "").trim()}\"")
        val appToken = (secret("LUME_APP_TOKEN", "appToken") ?: "").trim()
        val salt = intArrayOf(0x4c, 0x75, 0x6d, 0x65, 0x2a, 0x9e, 0x13, 0x77, 0xc4, 0x58, 0x21, 0xb6, 0x0f, 0xe3, 0x5a, 0x91)
        val tokenX = appToken.toByteArray().mapIndexed { i, b -> "%02x".format((b.toInt() and 0xff) xor salt[i % salt.size]) }.joinToString("")
        buildConfigField("String", "LUME_APP_TOKEN_X", "\"$tokenX\"")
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
