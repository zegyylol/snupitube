# Snupitube

Baixador open source de vídeos e áudios do **YouTube, TikTok, Instagram, Facebook e Twitch** (clipes e VODs
completas), sem marca d'água. App Android (APK) + site responsivo.

- Vídeo: MP4, MOV, WEBM
- Áudio: MP3, WAV, OGG
- Futuro: imagens (JPG/JPEG/PNG) e GIFs

Use para baixar o seu próprio conteúdo ou conteúdo que você tem permissão para baixar.

## Baixar o app

Pegue o APK na página de [Releases](https://github.com/zegyylol/snupitube/releases/latest). Para a maioria dos
celulares, use o `arm64-v8a`. Requer Android 10 ou mais novo.

## Documentação

- [Arquitetura](docs/ARQUITETURA.md)
- [Roadmap](docs/ROADMAP.md)
- [Fase 0: prova de conceito](docs/FASE-0.md)
- [ADR 0001: Kotlin nativo](docs/adr/0001-kotlin-nativo.md)
- [Como publicar uma versão](docs/LANCAMENTO.md)

## Estrutura

```
shared/   regras comuns (Kotlin Multiplatform): plataformas, formatos, argumentos do yt-dlp
android/  app Android (Jetpack Compose), Android 10 ou mais novo
poc/      CLI da Fase 0 para testar os comandos no PC
docs/     arquitetura, decisões e roadmap
```

## Compilar o APK

Requer JDK 17+ e o Android SDK (caminho em `local.properties`, campo `sdk.dir`).

```powershell
.\gradlew :android:assembleDebug
```

Os APKs saem em `android/build/outputs/apk/debug/`, um por arquitetura (use o `arm64-v8a` na maioria dos celulares).

## Licença

[GPL-3.0-or-later](LICENSE).
