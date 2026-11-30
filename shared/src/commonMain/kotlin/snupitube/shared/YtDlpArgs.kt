package snupitube.shared

/**
 * Traduz um [DownloadRequest] nos argumentos do yt-dlp (sem o executável).
 * Regra: preferir codecs que permitem remux; recodificar só quando não houver jeito.
 */
object YtDlpArgs {
    const val OUTPUT_TEMPLATE = "%(title).150B [%(id)s].%(ext)s"

    // MP4/MOV: exclui VP9/AV1 (pouco compatíveis em MP4) e pega a maior resolução do resto (H.264, H.265 e
    // formatos de codec desconhecido, como os progressivos do Instagram/Facebook). Se só houver VP9/AV1, usa.
    private const val COMPATIBLE = "[vcodec!~=?'^(vp|av0)']"
    private const val AAC = "[acodec~='^(mp4a|aac)']"
    private const val COMPATIBLE_FIRST = "bv*$COMPATIBLE+ba$AAC/bv*$COMPATIBLE+ba/b$COMPATIBLE/bv*+ba/b"
    private const val WEBM_FIRST = "bv*[ext=webm]+ba[ext=webm]/b[ext=webm]/bv*+ba/b"
    private const val BEST_AUDIO = "ba/b"

    // No TikTok o formato "audio" é a faixa do "som" (pode ser só a música, sem a voz do vídeo).
    private const val TIKTOK_AUDIO = "ba[format_id!=audio]/b[format_id!=audio]/ba/b"

    /**
     * [workDir] precisa ser exclusivo deste pedido (use [DownloadRequest.jobId]): o yt-dlp apaga o arquivo
     * intermediário após converter, e ele tem o mesmo nome do resultado de outro formato do mesmo vídeo.
     * Quem chama move o resultado para o destino final.
     *
     * Trecho de HLS ([hlsCut], de [Hls.cut]): em vez de `--download-sections`, o ffmpeg lê a playlist recortada
     * (o [infoJson] aponta para ela) e corta na saída. Com [infoJson] (saída de `-J` com [selection]) o yt-dlp
     * não extrai o vídeo de novo e a URL não vai no comando.
     */
    fun build(request: DownloadRequest, workDir: String, hlsCut: HlsCut? = null, infoJson: String? = null): List<String> =
        buildList {
            addAll(listOf("--no-playlist", "--windows-filenames", "-P", workDir, "-o", OUTPUT_TEMPLATE))
            // Downloads longos (VODs): tentar de novo e baixar fragmentos em paralelo.
            addAll(listOf("--retries", "10", "--fragment-retries", "infinite", "-N", "4"))
            // Embutir metadados regrava o arquivo inteiro: numa VOD de 12 GB foram ~25 min e 2x de espaço.
            if (!request.isFullVod) add("--embed-metadata")
            // Capítulos só no vídeo inteiro (num trecho apontariam para tempos que não existem).
            val chapters = if (!request.isFullVod && request.section == null) listOf("--embed-chapters") else emptyList()

            addAll(selection(request))
            val ext = request.format.extension
            when (request.format) {
                OutputFormat.MP4, OutputFormat.MOV ->
                    addAll(listOf("--merge-output-format", ext, "--remux-video", ext) + chapters)
                // Sem --merge-output-format: se as faixas não couberem em WEBM, o yt-dlp junta em MKV e o recode converte.
                OutputFormat.WEBM -> addAll(listOf("--recode-video", ext) + chapters)
                OutputFormat.MP3 -> addAll(listOf("-x", "--audio-format", "mp3", "--audio-quality", "0"))
                OutputFormat.WAV -> addAll(listOf("-x", "--audio-format", "wav"))
                OutputFormat.OGG -> addAll(listOf("-x", "--audio-format", "vorbis", "--audio-quality", "0"))
            }

            val section = request.section
            if (hlsCut != null) {
                // A playlist recortada é um arquivo local que aponta para segmentos https.
                addAll(listOf("--enable-file-urls", "--downloader", "m3u8:ffmpeg"))
                addAll(listOf("--downloader-args", "ffmpeg_i:-protocol_whitelist file,http,https,tcp,tls,crypto"))
                addAll(listOf("--downloader-args", "ffmpeg_o:-ss ${hlsCut.offsetSeconds} -t ${hlsCut.durationSeconds}"))
            } else if (section != null) {
                addAll(listOf("--download-sections", "*${section.startSeconds}-${section.endSeconds}"))
            }

            if (infoJson != null) addAll(listOf("--load-info-json", infoJson)) else add(request.link.url)
        }

    /** Escolha de formato e qualidade (-f e -S): a mesma no `-J` e no download. */
    fun selection(request: DownloadRequest): List<String> = buildList {
        val audio = if (request.link.platform == Platform.TIKTOK) TIKTOK_AUDIO else BEST_AUDIO
        val format = when (request.format) {
            OutputFormat.MP4, OutputFormat.MOV -> COMPATIBLE_FIRST
            OutputFormat.WEBM -> WEBM_FIRST
            OutputFormat.MP3, OutputFormat.WAV, OutputFormat.OGG -> audio
        }
        addAll(listOf("-f", format))
        // "res" no -S é a menor dimensão: 720 pega 1280x720 e também 720x1280 (Shorts, Reels, TikTok).
        val maxRes = request.quality.maxRes
        if (!request.format.isAudio && maxRes != null) addAll(listOf("-S", "res:$maxRes"))
    }

    /** Trechos da Twitch precisam do corte por segmento (ver [Hls]). */
    fun needsHlsCut(request: DownloadRequest): Boolean =
        request.section != null && request.link.kind == ContentKind.TWITCH_VOD
}
