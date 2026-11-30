package snupitube.android

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

/** Notificações que ficam depois do download (a de progresso é do [DownloadWorker]) e as de atualização. */
object Notifications {
    private const val DONE = "concluidos"
    private const val UPDATES = "atualizacoes"
    private const val UPDATE_ID = 1

    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(DONE, "Downloads concluídos", NotificationManager.IMPORTANCE_DEFAULT))
        manager.createNotificationChannel(NotificationChannel(UPDATES, "Atualizações do app", NotificationManager.IMPORTANCE_DEFAULT))
    }

    /** Sempre pergunta com qual app abrir (seletor do Android), como o usuário pediu. */
    fun openWithChooser(context: Context, uri: Uri, mime: String): Intent {
        val view = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            clipData = ClipData.newRawUri("", uri) // leva a permissão de leitura pelo seletor
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(view, "Abrir com").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun downloadDone(context: Context, notificationId: Int, title: String, file: Published) {
        createChannels(context)
        val builder = NotificationCompat.Builder(context, DONE)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("Download concluído")
            .setContentText(file.displayPath.substringAfterLast('/'))
            .setSubText(title)
            .setAutoCancel(true)
        file.uri?.let { uri ->
            builder.setContentIntent(
                PendingIntent.getActivity(
                    context, notificationId, openWithChooser(context, uri, file.mime),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
        }
        notify(context, notificationId, builder)
    }

    fun downloadFailed(context: Context, notificationId: Int, title: String, reason: String) {
        createChannels(context)
        notify(
            context, notificationId,
            NotificationCompat.Builder(context, DONE)
                .setSmallIcon(android.R.drawable.stat_notify_error)
                .setContentTitle("Download falhou")
                .setContentText(reason)
                .setSubText(title)
                .setStyle(NotificationCompat.BigTextStyle().bigText(reason))
                .setContentIntent(openApp(context))
                .setAutoCancel(true),
        )
    }

    fun updateAvailable(context: Context, version: String) {
        createChannels(context)
        notify(
            context, UPDATE_ID,
            NotificationCompat.Builder(context, UPDATES)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle("Snupitube $version disponível")
                .setContentText("Toque para atualizar pelo próprio app")
                .setContentIntent(openApp(context))
                .setAutoCancel(true),
        )
    }

    private fun openApp(context: Context) = PendingIntent.getActivity(
        context, 0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE,
    )

    private fun notify(context: Context, id: Int, builder: NotificationCompat.Builder) {
        val manager = NotificationManagerCompat.from(context)
        if (manager.areNotificationsEnabled()) {
            @Suppress("MissingPermission") // checado acima (areNotificationsEnabled cobre POST_NOTIFICATIONS)
            manager.notify(id, builder.build())
        }
    }
}
