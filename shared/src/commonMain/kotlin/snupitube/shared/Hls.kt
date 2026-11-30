package snupitube.shared

/**
 * Trecho de um HLS sem depender de busca no ffmpeg.
 *
 * O ffmpeg 7.1 do Android não busca direito no HLS fMP4 da Twitch: `-ss` antes do `-i` gera arquivo vazio e
 * `-live_start_index` é ignorado em playlist encerrada (começa do zero). Então montamos uma playlist só com os
 * segmentos do trecho ([playlist], com endereços absolutos); o ffmpeg baixa só eles e corta
 * [offsetSeconds] na saída, que funciona.
 */
data class HlsCut(val playlist: String, val offsetSeconds: Double, val durationSeconds: Long)

object Hls {
    /**
     * Recorta [playlist] (baixada de [playlistUrl]) para cobrir [range], somando as durações reais (#EXTINF).
     * Null se o trecho começar depois do fim.
     */
    fun cut(playlist: String, playlistUrl: String, range: TimeRange): HlsCut? {
        val header = mutableListOf("#EXTM3U")
        var map: String? = null // EXT-X-MAP/KEY em vigor no primeiro segmento incluído
        var key: String? = null
        val pending = mutableListOf<String>()
        val kept = mutableListOf<String>()
        var elapsed = 0.0
        var firstIndex = -1
        var offset = 0.0
        var index = 0

        for (raw in playlist.lineSequence()) {
            val line = raw.trim()
            when {
                line.isEmpty() || line == "#EXTM3U" || line == "#EXT-X-ENDLIST" -> {}
                line.startsWith("#EXT-X-VERSION") || line.startsWith("#EXT-X-TARGETDURATION") ->
                    if (firstIndex < 0 && pending.isEmpty()) header += line
                line.startsWith("#EXT-X-MAP") -> absolute(line, playlistUrl).let { if (firstIndex < 0) map = it else pending += it }
                line.startsWith("#EXT-X-KEY") -> absolute(line, playlistUrl).let { if (firstIndex < 0) key = it else pending += it }
                line.startsWith("#EXT-X-MEDIA-SEQUENCE") || line.startsWith("#EXT-X-PLAYLIST-TYPE") -> {}
                line.startsWith("#") -> pending += line
                else -> {
                    // URI: fecha o segmento.
                    val duration = pending.firstOrNull { it.startsWith("#EXTINF:") }
                        ?.removePrefix("#EXTINF:")?.substringBefore(',')?.trim()?.toDoubleOrNull() ?: return null
                    val start = elapsed
                    elapsed += duration
                    if (elapsed > range.startSeconds && start < range.endSeconds) {
                        if (firstIndex < 0) {
                            firstIndex = index
                            offset = range.startSeconds - start
                        }
                        kept += pending.filter { it.startsWith("#EXTINF:") || it.startsWith("#EXT-X-DISCONTINUITY") }
                        kept += resolve(playlistUrl, line)
                    }
                    pending.clear()
                    index++
                }
            }
        }
        if (firstIndex < 0) return null

        val text = buildList {
            addAll(header)
            add("#EXT-X-MEDIA-SEQUENCE:$firstIndex")
            add("#EXT-X-PLAYLIST-TYPE:VOD")
            key?.let(::add)
            map?.let(::add)
            addAll(kept)
            add("#EXT-X-ENDLIST")
        }.joinToString("\n", postfix = "\n")
        return HlsCut(text, offset, range.endSeconds - range.startSeconds)
    }

    private val URI_ATTR = Regex("URI=\"([^\"]+)\"")

    private fun absolute(tag: String, base: String) = URI_ATTR.replace(tag) { "URI=\"${resolve(base, it.groupValues[1])}\"" }

    /** Endereço relativo da playlist → absoluto (a playlist recortada fica num arquivo local). */
    fun resolve(base: String, uri: String): String = when {
        "://" in uri -> uri
        uri.startsWith("/") -> base.substringBefore("://") + "://" + base.substringAfter("://").substringBefore('/') + uri
        else -> base.substringBefore('?').substringBeforeLast('/') + "/" + uri
    }
}
