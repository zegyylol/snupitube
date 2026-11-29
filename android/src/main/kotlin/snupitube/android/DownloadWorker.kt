package snupitube.android

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import snupitube.shared.DownloadRequest
import snupitube.shared.Links
import snupitube.shared.OutputFormat
import snupitube.shared.YtDlpArgs
import java.io.File

class DownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val link = inputData.getString(KEY_URL)?.let(Links::parse) ?: return Result.failure(errorData("Link inválido"))
        val format = inputData.getString(KEY_FORMAT)?.let(OutputFormat::fromExtension)
            ?: return Result.failure(errorData("Formato inválido"))
        val request = DownloadRequest(link, format)
        val title = "${link.platform.displayName} → ${format.extension.uppercase()}"

        setForeground(foregroundInfo(title, null))

        // Pasta estável por pedido: se o download cair, tentar de novo continua de onde parou.
        val base = applicationContext.getExternalFilesDir(null) ?: applicationContext.filesDir
        val workDir = File(base, "trabalho/${request.jobId}")

        return try {
            YtDlp.init(applicationContext)
            YtDlp.updateIfStale(applicationContext)

            workDir.mkdirs()
            val ytRequest = YoutubeDLRequest(emptyList<String>()).addCommands(YtDlpArgs.build(request, workDir.path))

            var lastPercent = -1
            runYtDlp(ytRequest, id.toString()) { progress, _ ->
                val percent = progress.toInt().coerceIn(0, 100)
                if (percent != lastPercent) {
                    lastPercent = percent
                    setProgressAsync(workDataOf(KEY_PROGRESS to percent))
                    notificationManager().notify(id.hashCode(), notification(title, percent.takeIf { it > 0 }))
                }
            }

            setProgress(workDataOf(KEY_PROGRESS to 100))
            val files = workDir.listFiles().orEmpty().filter { it.isFile }
            // Salvar na galeria é uma cópia: precisa de espaço livre igual ao tamanho do arquivo.
            val needed = files.maxOfOrNull { it.length() } ?: 0
            if (base.usableSpace < needed) {
                return Result.failure(
                    errorData("Sem espaço para salvar: libere %.1f GB e tente de novo".format(needed / 1e9)),
                )
            }
            val saved = files.map { MediaSaver.save(applicationContext, it, format.isAudio) }
            workDir.deleteRecursively()
            Result.success(workDataOf(KEY_SAVED to saved.joinToString("\n")))
        } catch (e: CancellationException) {
            // Cancelado pelo usuário: apaga o parcial. Parado pelo sistema: mantém para retomar.
            if (stopReason == WorkInfo.STOP_REASON_CANCELLED_BY_APP) workDir.deleteRecursively()
            throw e
        } catch (e: YoutubeDL.CanceledException) {
            Result.failure(errorData("Cancelado"))
        } catch (e: Exception) {
            Result.failure(errorData(e.message ?: e.toString()))
        }
    }

    /** Executa o yt-dlp; se o WorkManager cancelar este trabalho, mata o processo. */
    private suspend fun runYtDlp(request: YoutubeDLRequest, processId: String, onProgress: (Float, Long) -> Unit) =
        coroutineScope {
            val killer = launch {
                try {
                    awaitCancellation()
                } finally {
                    YoutubeDL.destroyProcessById(processId)
                }
            }
            try {
                runInterruptible { YoutubeDL.execute(request, processId) { progress, eta, _ -> onProgress(progress, eta) } }
            } finally {
                killer.cancel()
            }
        }

    private fun errorData(message: String) = workDataOf(KEY_ERROR to message.takeLast(2000))

    private fun notificationManager() =
        applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun notification(title: String, percent: Int?) =
        NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(if (percent == null) "Preparando…" else "$percent%")
            .setProgress(100, percent ?: 0, percent == null)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel, "Cancelar",
                WorkManager.getInstance(applicationContext).createCancelPendingIntent(id),
            )
            .build()

    private fun foregroundInfo(title: String, percent: Int?): ForegroundInfo {
        notificationManager().createNotificationChannel(
            NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW),
        )
        return ForegroundInfo(id.hashCode(), notification(title, percent), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    companion object {
        const val TAG = "download"
        const val KEY_URL = "url"
        const val KEY_FORMAT = "format"
        const val KEY_PROGRESS = "progress"
        const val KEY_SAVED = "saved"
        const val KEY_ERROR = "error"
        private const val CHANNEL = "downloads"
        private const val CREATED_PREFIX = "created:"

        /** Momento em que o download foi pedido, para ordenar a lista (o WorkInfo não guarda isso). */
        fun createdAt(info: WorkInfo): Long =
            info.tags.firstOrNull { it.startsWith(CREATED_PREFIX) }?.removePrefix(CREATED_PREFIX)?.toLongOrNull() ?: 0

        fun enqueue(context: Context, request: DownloadRequest) {
            val work = OneTimeWorkRequestBuilder<DownloadWorker>()
                .setInputData(workDataOf(KEY_URL to request.link.url, KEY_FORMAT to request.format.extension))
                .addTag(TAG)
                .addTag("$CREATED_PREFIX${System.currentTimeMillis()}")
                .addTag("label:${request.link.platform.displayName} ${request.format.extension.uppercase()} · ${request.link.url}")
                .build()
            // Mesmo pedido em andamento: mantém. Se tinha falhado, um novo trabalho continua da pasta de trabalho.
            WorkManager.getInstance(context).enqueueUniqueWork(request.jobId, ExistingWorkPolicy.KEEP, work)
        }
    }
}
