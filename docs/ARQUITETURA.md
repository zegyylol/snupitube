# Arquitetura do Snupitube

Baixador open source (GPL-3.0) de vídeos e áudios do YouTube, TikTok, Instagram, Facebook e Twitch, sem marca d'água.

## Visão geral

```
                 ┌──────────────────────────┐
                 │  shared (Kotlin MPP)     │  plataformas, formatos,
                 │  regras + args do yt-dlp │  validação de links
                 └──────┬───────────┬───────┘
                        │           │
        ┌───────────────▼──┐   ┌────▼──────────────────┐
        │ android/ (APK)   │   │ server/ (Ktor)        │
        │ Compose + Work-  │   │ site responsivo +     │
        │ Manager          │   │ HTMX                  │
        │ yt-dlp NO APARE- │   │ yt-dlp/ffmpeg como    │
        │ LHO (youtubedl-  │   │ processos no servidor │
        │ android)         │   │                       │
        └──────────────────┘   └───────────────────────┘
```

O trabalho pesado (extrair o vídeo) é do **yt-dlp**, e a conversão é do **ffmpeg**. O nosso código decide
**quais argumentos** passar, e essa decisão mora no módulo `shared`, para o app e o site se comportarem igual.

## Módulos

| Módulo | Stack | Status |
|---|---|---|
| `shared` | Kotlin Multiplatform (alvos JVM e Android) | Pronto |
| `poc` | Kotlin/JVM, CLI que chama o yt-dlp do PC | Fase 0 (descartável) |
| `android` | Kotlin + Jetpack Compose + WorkManager + youtubedl-android 0.18.1. Android 10+ (minSdk 29) | Fase 1 |
| `server` | Kotlin + Ktor + HTML no servidor + HTMX | Fase 3 |
| `desktop` | Compose Multiplatform Desktop | Fase 6 |

## Formatos

Regra de ouro: **remuxar** (trocar só o container) sempre que possível, e **recodificar** só quando não houver jeito.

| Formato | Estratégia |
|---|---|
| MP4 / MOV | Evitar VP9/AV1 e pegar a maior resolução do resto (H.264, H.265 ou codec não informado). Só remux |
| WEBM | Preferir VP9 + Opus (YouTube). Nas outras plataformas, recodifica (lento) |
| MP3 | Recodifica (libmp3lame, VBR melhor qualidade) |
| OGG | Recodifica para Vorbis (extensão `.ogg` reconhecida por todos os players) |
| WAV | Decodifica sem compressão: arquivo grande, sem ganho de qualidade |

### Aprendizados da Fase 0

- **Pasta de trabalho exclusiva por download** (`DownloadRequest.jobId`): o yt-dlp apaga o arquivo intermediário
  depois de converter, e ele tem o mesmo nome do resultado de outro formato do mesmo vídeo (ex.: baixar MOV
  apagava o MP4 já baixado). `-P temp:` não resolve. O app/site baixa na pasta de trabalho e depois move o
  resultado. Como o `jobId` é estável, rodar de novo retoma um download interrompido.
- **TikTok:** o formato com marca d'água (`download`) existe mas nunca é escolhido. O formato `audio` é a faixa
  do "som" (pode não ter a voz do vídeo), então o áudio é extraído do vídeo.
- **Instagram:** em H.264 só há 720p (o 1080p é VP9). **Facebook:** só AV1, então o MP4 sai em AV1, e aparelhos
  antigos podem não reproduzir. Fase 2: opção "compatibilidade máxima" que recodifica para H.264.
- **TikTok em MP4** sai em H.265 1080p. Toca em celulares atuais; no Windows pode exigir a extensão HEVC.
- **WEBM recodificado** é muito lento: no PC de testes, 1080p leva de 3,5x a 6x a duração do vídeo
  (trecho de VOD de 2 min → 7 min; clipe de 30 s → 3 min). VOD completa em WEBM é inviável no celular.

Futuro: imagens (JPG/JPEG/PNG) e carrosséis via **gallery-dl**, e GIF gerado com ffmpeg (`palettegen`).
Por isso o app vai ter uma interface `Extractor` quando a Fase 5 chegar.

## Twitch

- **Clipes:** download simples.
- **VOD completa** (público principal: editores de vídeo): a Twitch entrega H.264 + AAC, então MP4/MOV saem por remux,
  na qualidade original (~3,3 GB por hora em 1080p60). Requisitos: checar espaço, escolher a pasta (SD/OTG),
  avisar sobre FAT32 (limite de 4 GB), retomada após queda (validada), fragmentos em paralelo, opções "só Wi-Fi"
  e "só carregando". **Sem embutir metadados/capítulos** na VOD completa, porque isso regrava o arquivo inteiro
  (Fase 0: 25 min e 2x de espaço para 12 GB). Capítulos poderão ir num arquivo à parte no futuro.
  WEBM em VOD completa: aviso forte (recodificar horas de vídeo).
- **Trecho de VOD:** `--download-sections`.
- Fora do escopo por enquanto: VODs só para inscritos e lives em andamento.

## Distribuição

APK por arquitetura (ABI splits, foco em arm64-v8a) no GitHub Releases e no F-Droid. **Não vai para a Play Store**,
porque a política da loja proíbe baixadores do YouTube. Sem Firebase nem SDKs proprietários.

## Aviso legal

Ferramenta para baixar o próprio conteúdo ou conteúdo com permissão. Os termos de uso precisam deixar isso claro.
