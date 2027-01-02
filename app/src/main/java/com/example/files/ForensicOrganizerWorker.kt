package com.example.files

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.R
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Keeps the organizer's work going while the screen is off or another app is open, with a notification that shows how far it is and can
 * stop it.
 *
 * It is a foreground service of the kind "data sync", which Android has for working on local files, among other things. Android's jobs
 * for long transfers are no help: they wait for a network, and this work needs none. Android 15 and newer stop such a service after six
 * hours a day. Then the journal knows how far it came, and the user can go on later.
 */
class ForensicOrganizerWorker : Service() {
    private val scope = MainScope()
    private var job: Job? = null
    private val desk by lazy { Desk.of(this) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) {
            job?.cancel()
            if (job?.isActive != true) stopSelf()
            return START_NOT_STICKY
        }
        // Android wants to see the notification within seconds, whatever comes next.
        showUp()
        val work = next
        next = null
        when {
            job?.isActive == true -> Unit // One after another. The screen offers nothing else in the meantime.
            work == null -> stopSelf()
            else -> job = scope.launch { run(work) }.also { current = it }
        }
        return START_NOT_STICKY
    }

    private suspend fun run(work: suspend (Desk) -> Unit) {
        val awake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "OmniNinja:organizer").apply { setReferenceCounted(false) }
        awake.acquire(LONGEST)
        val teller = scope.launch {
            desk.stage.collect {
                notify(progress(it))
                delay(700) // Android throws more than a few a second away.
            }
        }
        try {
            work(desk)
            (desk.stage.value as? Stage.Done)?.let { tellTheEnd(it) }
        } finally {
            teller.cancel()
            if (awake.isHeld) awake.release()
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun showUp() {
        makeChannels(this)
        try {
            ServiceCompat.startForeground(this, NOTIFICATION, progress(desk.stage.value), if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0)
        } catch (e: RuntimeException) {
            // Today's six hours are used up, or the screen was closed in this very moment. It works as long as the app is open.
            Log.w(TAG, "No foreground service: ${e.javaClass.simpleName}")
        }
    }

    /** Android 15 and newer: the six hours of today are over. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        job?.cancel()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }

    private fun progress(stage: Stage): Notification {
        val (title, done, of) = when (stage) {
            is Stage.Reading -> Triple("Looking at file ${stage.done + 1} of ${stage.of}", stage.done, stage.of)
            is Stage.Working -> stage.progress.run {
                val files = if (of > 0) " file ${(done + 1).coerceAtMost(of)} of $of" else "..."
                Triple(
                    when (stage.chore) { Chore.Sort -> "Sorting"; Chore.Undo -> "Putting back"; Chore.Clear -> "Checking"; Chore.Pack -> "Packing" } + files,
                    (share * 1_000).toInt(), 1_000,
                )
            }
            else -> Triple("Working on your files", 0, 0)
        }
        val stop = PendingIntent.getService(this, 1, Intent(this, ForensicOrganizerWorker::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_steel_star)
            .setContentTitle(title)
            .setProgress(of, done, of == 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(page(this))
            .addAction(0, "STOP", stop)
            .build()
    }

    /** No names of files: this can stand on a locked screen. */
    private fun tellTheEnd(end: Stage.Done) = notify(
        NotificationCompat.Builder(this, CHANNEL_END)
            .setSmallIcon(R.drawable.ic_steel_star)
            .setContentTitle(if (end.chore == Chore.Undo) (if (end.problem == null) "Your files are back" else "Not everything is back") else "Your files are sorted")
            .setContentText(summary(end))
            .setStyle(NotificationCompat.BigTextStyle().bigText(summary(end)))
            .setContentIntent(page(this))
            .setAutoCancel(true)
            .build(),
        NOTIFICATION_END,
    )

    private fun notify(notification: Notification, number: Int = NOTIFICATION) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && ActivityCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        NotificationManagerCompat.from(this).notify(number, notification)
    }

    companion object {
        private const val TAG = "ForensicOrganizer"
        private const val STOP = "stop"
        private const val NOTIFICATION = 61
        private const val NOTIFICATION_END = 62
        private const val CHANNEL = "organizer"
        private const val CHANNEL_END = "organizer_end"

        /** In milliseconds. As long as Android lets such a service run in one day. */
        private const val LONGEST = 6 * 3_600_000L

        /** What the next start is for. It stays in this process, like the desk itself. */
        private var next: (suspend (Desk) -> Unit)? = null

        /**
         * Starts a work that goes on without the screen. Returns false if Android does not allow it right now.
         *
         * @param files what the work reads. Files that another app only shared with the screen can be read on as long as the work goes on
         */
        fun start(context: Context, files: List<String> = emptyList(), work: suspend (Desk) -> Unit): Boolean {
            // A single one that was taken back in the meantime would spoil the right to read all the others.
            val uris = files.filter { it.startsWith("content://") }.map(Uri::parse).filter { context.checkCallingOrSelfUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) == PackageManager.PERMISSION_GRANTED }
            val intent = Intent(context, ForensicOrganizerWorker::class.java)
            next = work
            if (uris.isNotEmpty()) {
                val shared = Intent(intent).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                shared.clipData = ClipData.newRawUri(null, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
                if (begin(context, shared)) return true
                // Too many for one message. Then each file shows for itself whether it can still be read.
            }
            return begin(context, intent).also { if (!it) next = null }
        }

        private fun begin(context: Context, intent: Intent) = try {
            ContextCompat.startForegroundService(context, intent)
            true
        } catch (e: RuntimeException) {
            Log.w(TAG, "Not started: ${e.javaClass.simpleName}")
            false
        }

        fun stop(context: Context) {
            try {
                context.startService(Intent(context, ForensicOrganizerWorker::class.java).setAction(STOP))
            } catch (_: IllegalStateException) {
                // It is not running, and this app is not in front.
            }
        }

        private var current: Job? = null

        /** For Code Red: stops the work, and takes all locked and recorded files with it. Without the vault nobody could read them anyway. */
        suspend fun wipe(context: Context) {
            current?.cancelAndJoin()
            Desk.of(context).wipe()
            NotificationManagerCompat.from(context).run {
                cancel(NOTIFICATION)
                cancel(NOTIFICATION_END)
            }
        }

        /** Takes the news away once the user has seen the screen. */
        fun seen(context: Context) = NotificationManagerCompat.from(context).cancel(NOTIFICATION_END)

        private fun page(context: Context) = PendingIntent.getActivity(context, 0, OrganizerActivity.intent(context, picksNow = false).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        private fun makeChannels(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            context.getSystemService(NotificationManager::class.java).createNotificationChannels(
                listOf(
                    NotificationChannel(CHANNEL, "Sorting files", NotificationManager.IMPORTANCE_LOW),
                    NotificationChannel(CHANNEL_END, "Sorting is done", NotificationManager.IMPORTANCE_DEFAULT),
                ),
            )
        }
    }
}

/** What came out of the work, in one or two sentences. */
internal fun summary(end: Stage.Done): String {
    val errands = end.run.errands
    fun files(count: Int) = if (count == 1) "1 file" else "$count files"
    val parts = when (end.chore) {
        Chore.Undo -> listOfNotNull(
            "${files(errands.count { it.step == Step.Undone })} put back.",
            errands.count { it.step == Step.Locked }.takeIf { it > 0 }?.let { "${files(it)} ${if (it == 1) "stays" else "stay"} in quarantine." },
        )
        else -> listOfNotNull(
            files(errands.count { it.isSafe }) + (if (end.run.isMove) " moved." else " copied."),
            errands.count { it.step == Step.Locked }.takeIf { it > 0 }?.let { "${files(it)} locked up." },
            errands.count { it.step == Step.Failed }.takeIf { it > 0 }?.let { "${files(it)} did not work." },
            errands.count { it.isSafe && end.run.isMove && !it.isOriginalGone }.takeIf { it > 0 }?.let { "${files(it)} could only be copied." },
            errands.count { it.step == Step.Waiting }.takeIf { it > 0 }?.let { "${files(it)} still ${if (it == 1) "waits" else "wait"}." },
        )
    }
    return (parts + listOfNotNull(end.problem)).joinToString(" ")
}
