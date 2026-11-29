# ADR 0001: App Android em Kotlin nativo (e não React Native)

- **Status:** aceito
- **Data:** 2026-11-29

## Contexto

O projeto tem um site responsivo e um app Android distribuído por APK, open source. A função principal do app é
baixar arquivos grandes (inclusive VODs da Twitch com horas de duração) de forma confiável. O desenvolvedor tem
experiência básica em Kotlin/Java e pouca em JS/React.

## Opções

1. **JavaScript + React Native:** uma linguagem para site e app, mas download em segundo plano e yt-dlp no
   aparelho exigiriam pontes nativas em Kotlin de qualquer jeito. Na prática, o app dependeria do servidor.
2. **Kotlin nativo + Jetpack Compose:** acesso total ao Android (WorkManager, foreground service, MediaStore,
   menu "Compartilhar") e yt-dlp no aparelho via `youtubedl-android`, como fazem Seal e YTDLnis.

## Decisão

Kotlin nativo. O backend do site também em Kotlin (Ktor), e as regras comuns em um módulo Kotlin Multiplatform.

## Consequências

- (+) Uma linguagem no projeto inteiro, alinhada à experiência do desenvolvedor.
- (+) Extração no aparelho: sem custo de servidor e bem menos bloqueios por IP.
- (+) Caminho aberto para um app desktop com Compose Multiplatform (editores de vídeo).
- (−) Sem iOS sem um projeto à parte.
- (−) APK grande (Python + yt-dlp + ffmpeg embutidos), mitigado com ABI splits.
