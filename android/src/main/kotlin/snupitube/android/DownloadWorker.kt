package snupitube.android

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.youtubedl_android.YoutubeDLResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import snupitube.shared.Hls
import snupitube.shared.HlsCut
import java.io.File
import java.net.URL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import snupitube.shared.DownloadRequest
import snupitube.shared.Links
import snupitube.shared.OutputFormat
import snupitube.shared.Quality
import snupitube.shared.TimeRange
import snupitube.shared.YtDlpArgs

class DownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    /** A de progresso some quando o trabalho termina; a de concluído/falhou usa outro id e fica. */
    private val doneNotificationId get() = id.hashCode() + 1

    /** Etapa mostrada na tela e na notificação. */
    enum class Stage(val text: String) {
        QUEUED("Na fila"), PREPARING("Preparando…"), DOWNLOADING(""), CONVERTING("Convertendo…")
    }

    override suspend fun doWork(): Result {
        val request = inputData.toRequest() ?: return Result.failure(errorData("Pedido inválido"))
        val title = label(request)
        val workDir = Storage.workDir(request.jobId)

        report(title, Stage.QUEUED, null)
        setForeground(foregroundInfo(title))

        // Últimas linhas do yt-dlp/ffmpeg (stdout + stderr): viram a mensagem de erro se algo falhar.
        val tail = ArrayDeque<String>()
        val sectionSeconds = request.section?.let { (it.endSeconds - it.startSeconds).toDouble() }
        val infoFile = File(applicationContext.cacheDir, "info-${request.jobId}.json")

        return try {
            // Um por vez: vários yt-dlp + ffmpeg juntos travam celulares mais simples.
            oneAtATime.withPermit {
                report(title, Stage.PREPARING, null)
                YtDlp.init(applicationContext)
                YtDlp.updateIfStale(applicationContext)

                workDir.mkdirs()
                val cut = if (YtDlpArgs.needsHlsCut(request)) prepareHlsCut(request, infoFile) else null
                val args = YtDlpArgs.build(request, workDir.path, cut, infoFile.path.takeIf { cut != null })
                val ytRequest = YoutubeDLRequest(emptyList<String>()).addCommands(args)
                var last: Pair<Stage, Int?>? = null
                var sectionProgress = 0f
                runYtDlp(ytRequest, id.toString()) { progress, line ->
                    if (line.isNotBlank() && !PROGRESS_LINE.containsMatchIn(line)) {
                        tail.addLast(line)
                        if (tail.size > TAIL_LINES) tail.removeFirst()
                    }
                    // Trecho: quem baixa é o ffmpeg, que informa "time=HH:MM:SS"; o % vem da duração do trecho.
                    // (O % da biblioteca não serve aqui: ela devolve 99% para qualquer linha do ffmpeg.)
                    val effective = if (sectionSeconds == null) progress else {
                        FFMPEG_TIME.find(line)?.destructured?.let { (h, m, s) ->
                            sectionProgress = ((h.toInt() * 3600 + m.toInt() * 60 + s.toDouble()) / sectionSeconds * 100).toFloat()
                        }
                        sectionProgress
                    }
                    val stage = when {
                        POSTPROCESSORS.containsMatchIn(line) -> Stage.CONVERTING
                        effective > 0 -> Stage.DOWNLOADING
                        else -> Stage.PREPARING
                    }
                    // Depois de começar a converter, linhas de progresso do ffmpeg não voltam para "%".
                    val current = if (last?.first == Stage.CONVERTING) Stage.CONVERTING else stage
                    val percent = effective.toInt().coerceIn(0, 100).takeIf { current == Stage.DOWNLOADING }
                    if (last != current to percent) {
                        last = current to percent
                        report(title, current, percent)
                    }
                }

                val saved = workDir.listFiles().orEmpty().filter { it.isFile }
                    .map { Storage.publish(applicationContext, it, request.format.isAudio) }
                workDir.deleteRecursively()
                val main = saved.firstOrNull() ?: error("O yt-dlp terminou sem gerar arquivo")
                Notifications.downloadDone(applicationContext, doneNotificationId, title, main)
                Result.success(
                    workDataOf(
                        KEY_SAVED to saved.joinToString("\n") { it.displayPath },
                        KEY_URI to main.uri?.toString(),
                        KEY_MIME to main.mime,
                    ),
                )
            }
        } catch (e: CancellationException) {
            // Cancelado pelo usuário: apaga o parcial. Parado pelo sistema: mantém para retomar.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && stopReason == WorkInfo.STOP_REASON_CANCELLED_BY_APP) workDir.deleteRecursively()
            throw e
        } catch (e: YoutubeDL.CanceledException) {
            Result.failure(errorData("Cancelado"))
        } catch (e: Exception) {
            // Falhou sem baixar nada (link inválido, vídeo privado...): não deixa pasta vazia para trás.
            if (workDir.listFiles().isNullOrEmpty()) workDir.delete()
            Log.w("Snupitube", "Falhou: $title\n" + tail.joinToString("\n"), e)
            val reason = tail.lastOrNull { it.contains("ERROR") } ?: tail.lastOrNull() ?: e.message ?: e.toString()
            Notifications.downloadFailed(applicationContext, doneNotificationId, title, reason)
            Result.failure(errorData(reason))
        } finally {
            // JSON e playlist recortada do trecho: refeitos a cada tentativa.
            infoFile.delete()
            File(infoFile.parentFile, infoFile.nameWithoutExtension + ".m3u8").delete()
        }
    }

    /**
     * Trecho de VOD da Twitch (ver [snupitube.shared.Hls]): `yt-dlp -J` escolhe o formato, a playlist dele é
     * recortada para os segmentos do trecho, e o JSON passa a apontar para a playlist recortada (arquivo local).
     * O download reaproveita o JSON, sem extrair o vídeo de novo.
     */
    private suspend fun prepareHlsCut(request: DownloadRequest, infoFile: File): HlsCut {
        val section = requireNotNull(request.section)
        val probe = YoutubeDLRequest(request.link.url).addCommands(listOf("--no-playlist", "-J") + YtDlpArgs.selection(request))
        // stdout puro (sem stderr misturado): é o JSON.
        val info = JSONObject(runYtDlp(probe, "$id-info", mergeStderr = false) { _, _ -> }.out)
        val url = info.optString("url")
        check(url.isNotEmpty() && info.optString("protocol").startsWith("m3u8")) { "O formato escolhido não é HLS" }

        val playlist = withContext(Dispatchers.IO) { URL(url).readText() }
        val cut = Hls.cut(playlist, url, section) ?: error("O trecho começa depois do fim do vídeo")
        val local = File(infoFile.parentFile, infoFile.nameWithoutExtension + ".m3u8").apply { writeText(cut.playlist) }

        // file: (o yt-dlp só aceita com --enable-file-urls). Ele refaz a escolha de formato a partir da lista
        // "formats", então a URL é trocada lá também.
        val localUrl = local.toURI().toString()
        info.put("url", localUrl)
        val formats = info.optJSONArray("formats")
        for (i in 0 until (formats?.length() ?: 0)) {
            val format = formats!!.getJSONObject(i)
            if (format.optString("format_id") == info.optString("format_id")) format.put("url", localUrl)
        }
        infoFile.writeText(info.toString())
        return cut
    }

    /** Executa o yt-dlp; se o WorkManager cancelar este trabalho, mata o processo. */
    private suspend fun runYtDlp(
        request: YoutubeDLRequest,
        processId: String,
        mergeStderr: Boolean = true,
        onLine: (Float, String) -> Unit,
    ): YoutubeDLResponse =
        coroutineScope {
            val killer = launch {
                try {
                    awaitCancellation()
                } finally {
                    YoutubeDL.destroyProcessById(processId)
                }
            }
            try {
                // redirectErrorStream: as mensagens do ffmpeg (progresso de trechos e erros) vêm pelo stderr.
                runInterruptible {
                    YoutubeDL.execute(request, processId, redirectErrorStream = mergeStderr) { progress, _, line ->
                        onLine(progress, line)
                    }
                }
            } finally {
                killer.cancel()
            }
        }

    private fun report(title: String, stage: Stage, percent: Int?) {
        setProgressAsync(workDataOf(KEY_STAGE to stage.name, KEY_PROGRESS to (percent ?: -1)))
        notificationManager().notify(id.hashCode(), notification(title, stage, percent))
    }

    private fun errorData(message: String) = workDataOf(KEY_ERROR to message.takeLast(2000))

    private fun notificationManager() =
        applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun notification(title: String, stage: Stage, percent: Int?) =
        NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(if (percent != null) "$percent%" else stage.text)
            .setProgress(100, percent ?: 0, percent == null && stage != Stage.QUEUED)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel, "Cancelar",
                WorkManager.getInstance(applicationContext).createCancelPendingIntent(id),
            )
            .build()

    private fun foregroundInfo(title: String): ForegroundInfo {
        notificationManager().createNotificationChannel(
            NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW),
        )
        return ForegroundInfo(
            id.hashCode(), notification(title, Stage.QUEUED, null), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        )
    }

    companion object {
        const val TAG = "download"
        const val KEY_PROGRESS = "progress"
        const val KEY_STAGE = "stage"
        const val KEY_SAVED = "saved"
        const val KEY_ERROR = "error"
        const val KEY_URI = "uri"
        const val KEY_MIME = "mime"
        private const val KEY_URL = "url"
        private const val KEY_FORMAT = "format"
        private const val KEY_SECTION = "section"
        private const val KEY_QUALITY = "quality"
        private const val CHANNEL = "downloads"
        private const val CREATED_PREFIX = "created:"
        private const val LABEL_PREFIX = "label:"

        private val oneAtATime = Semaphore(1)
        private const val TAIL_LINES = 30
        private val PROGRESS_LINE = Regex("^\\[download]\\s+[\\d.]+%|^frame=|^size=")
        private val FFMPEG_TIME = Regex("time=(\\d+):(\\d{2}):(\\d{2}(?:\\.\\d+)?)")

        /** Linhas do yt-dlp que indicam conversão/junção pelo ffmpeg. */
        private val POSTPROCESSORS =
            Regex("^\\[(Merger|ExtractAudio|VideoConvertor|VideoRemuxer|FixupM3u8|FixupTimestamp|Metadata|EmbedChapters)]")

        /** Momento em que o download foi pedido, para ordenar a lista (o WorkInfo não guarda isso). */
        fun createdAt(info: WorkInfo): Long =
            info.tags.firstOrNull { it.startsWith(CREATED_PREFIX) }?.removePrefix(CREATED_PREFIX)?.toLongOrNull() ?: 0

        fun labelOf(info: WorkInfo): String =
            info.tags.firstOrNull { it.startsWith(LABEL_PREFIX) }?.removePrefix(LABEL_PREFIX) ?: "Download"

        fun label(request: DownloadRequest): String = buildString {
            append("${request.link.platform.displayName} ${request.format.extension.uppercase()}")
            if (!request.format.isAudio && request.quality != Quality.BEST) append(" ${request.quality.label}")
            request.section?.let { append(" · trecho ${clock(it.startSeconds)}–${clock(it.endSeconds)}") }
        }

        private fun clock(seconds: Long) = "%d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60)

        private fun androidx.work.Data.toRequest(): DownloadRequest? {
            val link = getString(KEY_URL)?.let(Links::parse) ?: return null
            val format = getString(KEY_FORMAT)?.let(OutputFormat::fromExtension) ?: return null
            val section = getString(KEY_SECTION)?.let(TimeRange::parse)
            val quality = getString(KEY_QUALITY)?.let { runCatching { Quality.valueOf(it) }.getOrNull() } ?: Quality.BEST
            return DownloadRequest(link, format, section, quality)
        }

        fun enqueue(context: Context, request: DownloadRequest) {
            val data = workDataOf(
                KEY_URL to request.link.url,
                KEY_FORMAT to request.format.extension,
                KEY_SECTION to request.section?.let { "${it.startSeconds}-${it.endSeconds}" },
                KEY_QUALITY to request.quality.name,
            )
            val work = OneTimeWorkRequestBuilder<DownloadWorker>()
                .setInputData(data)
                .addTag(TAG)
                .addTag("$CREATED_PREFIX${System.currentTimeMillis()}")
                .addTag("$LABEL_PREFIX${label(request)} · ${request.link.url}")
                .build()
            // Mesmo pedido em andamento: mantém. Se tinha falhado, um novo trabalho continua da pasta de trabalho.
            WorkManager.getInstance(context).enqueueUniqueWork(request.jobId, ExistingWorkPolicy.KEEP, work)
        }
    }
}
