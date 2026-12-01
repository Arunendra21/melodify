package app.melodify.transfer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import app.melodify.App
import app.melodify.MainActivity
import app.melodify.data.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File

/**
 * Runs a transfer in the background with a progress notification (and a Stop button), so it keeps
 * going while you use other apps. When it needs you (review) or finishes, it posts a notification.
 */
class TransferService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var work: Job? = null
    private var wake: PowerManager.WakeLock? = null
    private lateinit var nm: NotificationManager

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_PROGRESS, "Transfer progress", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CH_DONE, "Transfer finished", NotificationManager.IMPORTANCE_DEFAULT))
        val n = progress("Preparing your transfer", null, 0, 0)
        if (Build.VERSION.SDK_INT >= 29) startForeground(ID_PROGRESS, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else startForeground(ID_PROGRESS, n)
        wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "melodify:transfer").apply { acquire(6 * 60 * 60 * 1000L) }
        nm.cancel(ID_DONE)
        scope.launch { App.get(this@TransferService).transfer.phase.collectLatest(::show) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = App.get(this)
        val engine = app.transfer
        when (intent?.action) {
            ACTION_STOP -> { work?.cancel(); stopSelf() }
            ACTION_START -> if (work?.isActive != true) {
                val source = savedSource(this) ?: return START_NOT_STICKY.also { stopSelf() }
                val options = pendingOptions ?: return START_NOT_STICKY.also { stopSelf() }
                work = scope.launch(Dispatchers.IO) { engine.run(source, options) }
            }
            ACTION_FINISH -> if (work?.isActive != true) {
                val source = savedSource(this) ?: return START_NOT_STICKY.also { stopSelf() }
                val (jobId, options, accepted) = pendingFinish ?: return START_NOT_STICKY.also { stopSelf() }
                work = scope.launch(Dispatchers.IO) { engine.write(jobId, source, options, accepted) }
            }
        }
        return START_NOT_STICKY
    }

    private fun show(p: TransferPhase) {
        when (p) {
            is TransferPhase.Matching -> nm.notify(ID_PROGRESS, progress("Finding songs on YouTube Music", "${p.done} of ${p.total}" + if (p.current.isNotEmpty()) " • ${p.current}" else "", p.done, p.total))
            is TransferPhase.Writing -> nm.notify(ID_PROGRESS, progress("Adding songs to your library", null, 0, 0))
            is TransferPhase.Review -> finish("Almost done: check ${p.uncertain.size} songs", "Tap to pick the right matches and finish.")
            is TransferPhase.Done -> {
                if (savedSource(this)?.source == "spotify") App.get(this).settings.lastSpotifySync.value = System.currentTimeMillis()
                finish("Your music is in Melodify",
                "${p.report.likedAdded} liked songs added, ${p.report.playlists.size} playlists copied. Tap to see the report.")
            }
            is TransferPhase.Failed -> finish("Transfer stopped", p.message)
            TransferPhase.Idle -> Unit
        }
    }

    private fun openApp() = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN, "transfer")
        .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun progress(title: String, text: String?, done: Int, total: Int): Notification {
        val stop = PendingIntent.getService(this, 1, Intent(this, TransferService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CH_PROGRESS).setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title).setContentText(text).setProgress(total, done, total == 0)
            .setOngoing(true).setOnlyAlertOnce(true).setContentIntent(openApp())
            .addAction(Notification.Action.Builder(null, "Stop", stop).build()).build()
    }

    private fun finish(title: String, text: String) {
        nm.notify(ID_DONE, Notification.Builder(this, CH_DONE).setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(title).setContentText(text).setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(openApp()).setAutoCancel(true).build())
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        wake?.takeIf { it.isHeld }?.release()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CH_PROGRESS = "transfer"
        private const val CH_DONE = "transfer_done"
        private const val ID_PROGRESS = 41
        private const val ID_DONE = 42
        const val ACTION_START = "app.melodify.transfer.START"
        const val ACTION_FINISH = "app.melodify.transfer.FINISH"
        const val ACTION_STOP = "app.melodify.transfer.STOP"

        @Volatile var pendingOptions: TransferOptions? = null
        @Volatile var pendingFinish: Triple<Long, TransferOptions, Map<String, Song>>? = null

        private fun sourceFile(ctx: Context) = File(ctx.filesDir, "transfer_source.json")
        fun saveSource(ctx: Context, s: SourceLibrary) = sourceFile(ctx).writeText(s.toJson().toString())
        fun savedSource(ctx: Context): SourceLibrary? = runCatching { SourceLibrary.fromJson(JSONObject(sourceFile(ctx).readText())) }.getOrNull()

        fun start(ctx: Context, options: TransferOptions) {
            pendingOptions = options
            ctx.startForegroundService(Intent(ctx, TransferService::class.java).setAction(ACTION_START))
        }

        fun finish(ctx: Context, jobId: Long, options: TransferOptions, accepted: Map<String, Song>) {
            pendingFinish = Triple(jobId, options, accepted)
            ctx.startForegroundService(Intent(ctx, TransferService::class.java).setAction(ACTION_FINISH))
        }
    }
}
