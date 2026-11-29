package snupitube.android

import android.content.Context
import android.util.Log
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL

/** Inicializa o yt-dlp/ffmpeg embutidos uma vez e mantém o yt-dlp atualizado (as plataformas mudam toda semana). */
object YtDlp {
    private const val PREFS = "ytdlp"
    private const val LAST_UPDATE = "last_update"
    private const val UPDATE_INTERVAL_MS = 24 * 60 * 60 * 1000L

    @Volatile private var ready = false

    @Synchronized
    fun init(context: Context) {
        if (ready) return
        YoutubeDL.init(context)
        FFmpeg.init(context)
        ready = true
    }

    /** Atualiza no máximo uma vez por dia. Falha de rede não impede o download com a versão atual. */
    fun updateIfStale(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (now - prefs.getLong(LAST_UPDATE, 0) < UPDATE_INTERVAL_MS) return
        try {
            YoutubeDL.updateYoutubeDL(context)
            prefs.edit().putLong(LAST_UPDATE, now).apply()
        } catch (e: Exception) {
            Log.w("YtDlp", "Não consegui atualizar o yt-dlp", e)
        }
    }
}
