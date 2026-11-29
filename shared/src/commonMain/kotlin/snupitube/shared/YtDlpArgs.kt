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
     */
    fun build(request: DownloadRequest, workDir: String): List<String> = buildList {
        addAll(listOf("--no-playlist", "--windows-filenames", "-P", workDir, "-o", OUTPUT_TEMPLATE))
        // Downloads longos (VODs): tentar de novo e baixar fragmentos em paralelo.
        addAll(listOf("--retries", "10", "--fragment-retries", "infinite", "-N", "4"))
        // Embutir metadados/capítulos regrava o arquivo inteiro: numa VOD de 12 GB foram ~25 min e 2x de espaço.
        val embed = !request.isFullVod
        if (embed) add("--embed-metadata")
        val chapters = if (embed) listOf("--embed-chapters") else emptyList()

        val ext = request.format.extension
        val audio = if (request.link.platform == Platform.TIKTOK) TIKTOK_AUDIO else BEST_AUDIO
        when (request.format) {
            OutputFormat.MP4, OutputFormat.MOV -> addAll(
                listOf("-f", COMPATIBLE_FIRST, "--merge-output-format", ext, "--remux-video", ext) + chapters,
            )
            // Sem --merge-output-format: se as faixas não couberem em WEBM, o yt-dlp junta em MKV e o recode converte.
            OutputFormat.WEBM -> addAll(listOf("-f", WEBM_FIRST, "--recode-video", ext) + chapters)
            OutputFormat.MP3 -> addAll(listOf("-f", audio, "-x", "--audio-format", "mp3", "--audio-quality", "0"))
            OutputFormat.WAV -> addAll(listOf("-f", audio, "-x", "--audio-format", "wav"))
            OutputFormat.OGG -> addAll(listOf("-f", audio, "-x", "--audio-format", "vorbis", "--audio-quality", "0"))
        }

        request.section?.let { addAll(listOf("--download-sections", "*${it.startSeconds}-${it.endSeconds}")) }
        add(request.link.url)
    }
}
