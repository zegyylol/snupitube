plugins {
    id("com.android.application")
    kotlin("plugin.compose")
}

android {
    namespace = "snupitube.android"
    // Compose/AndroidX atuais exigem compilar contra a API 37.2. targetSdk segue em 36.
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        // Não mudar depois de publicar: o Android trata outro ID como outro app (sem atualização).
        applicationId = "io.github.zegyylol.snupitube"
        minSdk = 30 // Android 11+: cria arquivos direto em Download/Filmes/Música sem pedir permissão
        targetSdk = 36
        versionCode = 2
        versionName = "0.2.0"
    }

    // Um APK por arquitetura: Python + yt-dlp + ffmpeg pesam muito em um APK universal.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = false
        }
    }

    buildTypes {
        // Debug com outro ID: convive no celular com a versão publicada (assinaturas diferentes).
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        // Release sai sem assinatura; quem assina é scripts/assinar-apks.ps1, com a chave fora do repositório.
        // shortcut: sem R8/minify por enquanto (o youtubedl-android usa reflexão via Jackson).
        release {
            isMinifyEnabled = false
        }
    }

    // O youtubedl-android executa os binários direto da pasta de bibliotecas nativas.
    packaging {
        jniLibs.useLegacyPackaging = true
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(project(":shared"))

    implementation(platform("androidx.compose:compose-bom:2026.11.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.work:work-runtime-ktx:2.12.0")

    implementation("io.github.junkfood02.youtubedl-android:library:0.18.1")
    implementation("io.github.junkfood02.youtubedl-android:ffmpeg:0.18.1")
}
