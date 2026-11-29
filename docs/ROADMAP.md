# Roadmap

| Fase | Entrega | Status |
|---|---|---|
| 0. Prova de conceito | Módulo `shared` (plataformas, formatos, argumentos do yt-dlp) + CLI `poc` para validar cada plataforma × formato, incluindo uma VOD longa. Ver [FASE-0.md](FASE-0.md) | Concluída |
| 1. MVP do app | Colar link ou "Compartilhar" → MP4 ou MP3 → galeria/Música, download em segundo plano | Concluída (2026-11-29). Testada no Infinix X6532 (Android 14, armeabi-v7a): YouTube, Shorts, TikTok (via "Compartilhar"), Instagram, Facebook e clipe da Twitch; MP4, MP3 e OGG; VOD com progresso real e cancelamento (apaga o parcial). Não testado no celular: VOD até o fim (o aparelho tinha 5 GB livres), MOV/WEBM/WAV |
| 2. App completo | 6 formatos, qualidade, fila, histórico, atualização do yt-dlp, Twitch (clipes, trechos, VOD completa com pausa/retomada, escolha de pasta via SAF para não precisar de 2x de espaço) e trecho de VOD na interface. Status "Convertendo…" depois dos 100%. Ícone do app | Próxima |
| 3. Site | Ktor, página responsiva e acessível, limite de duração e de requisições por IP, limpeza de temporários | — |
| 4. Distribuição | Builds reproduzíveis, F-Droid, GitHub Releases | — |
| 5. Imagens/GIFs | gallery-dl, JPG/JPEG/PNG, geração de GIF | — |
| 6. App desktop | Compose Desktop (Windows/Linux/macOS), voltado para editores | — |
