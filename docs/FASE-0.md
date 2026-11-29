# Fase 0: prova de conceito

Objetivo: confirmar que os argumentos gerados pelo módulo `shared` funcionam de verdade em cada plataforma e
formato, **antes** de escrever o app.

**Status: concluída em 2026-11-29.** Os aprendizados estão em [ARQUITETURA.md](ARQUITETURA.md#aprendizados-da-fase-0).

## Pré-requisitos

- `yt-dlp` e `ffmpeg` no PATH (ou a variável `YTDLP` apontando para o executável do yt-dlp).
- Java 17 ou mais novo para rodar o Gradle: `JAVA_HOME` apontando para ele (o JDK que vem com o IntelliJ, em
  `...\IntelliJ IDEA <versão>\jbr`, serve). Pelo painel Gradle do IntelliJ isso já está resolvido.

## Como rodar

```powershell
.\gradlew :poc:run --args="<link> <formato> [inicio-fim]"
```

Exemplos:

```powershell
.\gradlew :poc:run --args="https://youtu.be/XXXX mp4"
.\gradlew :poc:run --args="https://www.twitch.tv/videos/123 mp4 00:10:00-00:12:30"
.\gradlew :poc:run --args="--simular https://www.tiktok.com/@x/video/1 mp3"
```

`--simular` só mostra o comando, sem baixar. Cada download roda em `downloads/.trabalho/<jobId>` e o resultado é
movido para `downloads/` (fora do git). Se falhar ou for interrompido, rodar o mesmo comando continua de onde parou.

## Resultado (2026-11-29, yt-dlp 2026.11.23, ffmpeg 9.1)

✅ ok · ⚠️ funciona com ressalva · — não testado

| Plataforma | MP4 | MOV | WEBM | MP3 | WAV | OGG | Sem marca d'água? |
|---|---|---|---|---|---|---|---|
| YouTube | ✅ H.264 1080p | ✅ H.264 1080p | ✅ VP9 4K nativo | ✅ | ✅ | ✅ | — |
| YouTube Shorts | ✅ H.264 1080x1920 | — | — | ✅ | — | — | — |
| TikTok | ✅ H.265 1080p | ✅ | ⚠️ recodifica (55 s p/ 60 s) | ✅ | ✅ | ✅ | ✅ formato `watermarked` descartado |
| Instagram (Reels) | ⚠️ H.264 só 720p | — | — | ✅ | — | — | ✅ |
| Facebook | ⚠️ só AV1 1440x1080 | — | — | ✅ | — | — | ✅ |
| Twitch clipe | ✅ H.264 1080p | ✅ | ⚠️ recodifica (3 min p/ 30 s) | ✅ | ✅ | ✅ | — |
| Twitch trecho de VOD (2 min) | ✅ duração exata | — | ⚠️ recodifica (7 min) | ✅ | — | — | — |
| Twitch VOD completa | ✅ ver abaixo | — | — | — | — | — | — |

A marca d'água do TikTok foi verificada pelo formato escolhido (o `download`, marcado como *watermarked* pelo
yt-dlp, não foi usado). Vale confirmar assistindo ao arquivo.

### VOD completa

- VOD: 3h48min10s (`twitch.tv/videos/2943877609`)
- Arquivo: MP4 de 12,27 GB, H.264 1080p60 + AAC, sem recodificar
- Download: ~6 min (22–40 MiB/s), mais ~25 min de pós-processamento por causa do `--embed-metadata`. Isso foi
  corrigido depois do teste: VOD completa não embute mais metadados (o download sem embutimento ainda não foi
  rodado de novo)
- Retomada: ✅ interrompido em 92%, continuou do fragmento 1261/1369
- Espaço: o disco E: não comportava o pico de ~2x do pós-processamento, então o teste terminou no C:

### Bugs encontrados e corrigidos

1. Baixar o mesmo vídeo em outro formato apagava o arquivo anterior. Corrigido com a pasta de trabalho exclusiva
   por download.
2. O áudio do TikTok vinha da faixa do "som", que pode não ter a voz do vídeo. Agora é extraído do vídeo.
3. MP4 do TikTok saía em 576p (só H.264). Agora sai em 1080p (H.265), evitando apenas VP9/AV1.
4. VOD completa regravava 12 GB para embutir metadados. Desligado para VOD completa.
