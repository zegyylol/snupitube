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
        minSdk = 29 // Android 10+: salva em Filmes/Música sem pedir permissão de armazenamento
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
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
