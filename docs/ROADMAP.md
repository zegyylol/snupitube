# Roadmap

| Fase | Entrega | Status |
|---|---|---|
| 0. Prova de conceito | Módulo `shared` (plataformas, formatos, argumentos do yt-dlp) + CLI `poc` para validar cada plataforma × formato, incluindo uma VOD longa. Ver [FASE-0.md](FASE-0.md) | Concluída |
| 1. MVP do app | Colar link ou "Compartilhar" → MP4 ou MP3 → galeria/Música, download em segundo plano | Concluída (2026-11-29). Testada no Infinix X6532 (Android 14, armeabi-v7a): YouTube, Shorts, TikTok (via "Compartilhar"), Instagram, Facebook e clipe da Twitch; MP4, MP3 e OGG; VOD com progresso real e cancelamento (apaga o parcial). Não testado no celular: VOD até o fim (o aparelho tinha 5 GB livres), MOV/WEBM/WAV |
| 2. App completo | **Feito (v0.2.0, testado no Infinix):** qualidade máxima (Melhor/1080p/720p/480p), trecho (início/fim) com corte exato na Twitch e no YouTube, salvar sem cópia (1x de espaço), fila de um download por vez, etapas "Na fila"/"Preparando"/"%"/"Convertendo", ícone, link colado com texto grudado, mensagens de erro reais do yt-dlp/ffmpeg. **Falta:** histórico que sobreviva a "Limpar"/reinício (hoje é a lista do WorkManager), opção "compatibilidade máxima" (recodificar para H.264), escolher outra pasta/cartão SD, "só Wi-Fi"/"só carregando", pausar e retomar pela tela | Em andamento |
| 3. Site | Ktor, página responsiva e acessível, limite de duração e de requisições por IP, limpeza de temporários | — |
| 4. Distribuição | Builds reproduzíveis, F-Droid, GitHub Releases | — |
| 5. Imagens/GIFs | gallery-dl, JPG/JPEG/PNG, geração de GIF | — |
| 6. App desktop | Compose Desktop (Windows/Linux/macOS), voltado para editores | — |
