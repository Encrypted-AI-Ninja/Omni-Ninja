package com.example.debug

import android.Manifest
import android.app.ApplicationExitInfo
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PersistableBundle
import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import com.example.MainActivity
import com.example.R
import com.example.data.Pathways
import com.example.data.SETTINGS
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Makes the debug drop by itself after a crash: the next time the app or the keyboard starts, it looks whether the last end was
 * one. Android runs it even if the user has already left the app again.
 */
class RoninDebugChopperWorker : JobService() {
    private val scope = MainScope()

    @VisibleForTesting
    var drop = { DebugDrop(this) }

    override fun onStartJob(job: JobParameters): Boolean {
        // From here on this crash is done, even if the drop should break. Otherwise it could come back forever.
        getSharedPreferences(SETTINGS, MODE_PRIVATE).edit { putLong(SEEN, job.extras.getLong(SEEN)) }
        scope.launch {
            try {
                announce(this@RoninDebugChopperWorker, drop().chop(), isAfterCrash = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // A crash in here would bring the next drop, and that one the next crash.
                Log.w("RoninDebugChopper", "No debug drop", e)
            }
            jobFinished(job, false)
        }
        return true
    }

    /** Android needs the room for something else. It may start over later. */
    override fun onStopJob(job: JobParameters) = true

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }

    companion object {
        private const val JOB = 5
        private const val NOTIFICATION = 5
        private const val CHANNEL = "debug_drop"
        private const val SEEN = "debug_last_end"

        /** In milliseconds after the start of the app. */
        private const val SOONEST = 20_000L
        private const val LATEST = 60_000L

        /** Called at each start of the app's process. Android keeps the reasons since version 11. */
        fun startAfterCrash(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
            val end = DebugReports.ends(context, most = 5).firstOrNull { it.reason in TROUBLES } ?: return
            val saved = context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE)
            if (end.timestamp <= saved.getLong(SEEN, 0)) return
            if (!Pathways(context).handoff.isOn) return
            // A starting app has no time for it. On a slow phone, Android would call the app frozen.
            val job = JobInfo.Builder(JOB, ComponentName(context, RoninDebugChopperWorker::class.java))
                .setMinimumLatency(SOONEST)
                .setOverrideDeadline(LATEST)
                .setExtras(PersistableBundle().apply { putLong(SEEN, end.timestamp) })
                .build()
            context.getSystemService(JobScheduler::class.java).schedule(job)
        }

        private val TROUBLES = setOf(
            ApplicationExitInfo.REASON_CRASH,
            ApplicationExitInfo.REASON_CRASH_NATIVE,
            ApplicationExitInfo.REASON_ANR,
            ApplicationExitInfo.REASON_INITIALIZATION_FAILURE,
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE,
        )

        /** Shows the way to the other apps. Does nothing if the user wants no notifications. */
        fun announce(context: Context, drop: DebugDrop.Drop, isAfterCrash: Boolean = false) {
            val isAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            if (!isAllowed) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.getSystemService(NotificationManager::class.java)
                    .createNotificationChannel(NotificationChannel(CHANNEL, "Debug drops", NotificationManager.IMPORTANCE_DEFAULT))
            }
            val text = (if (isAfterCrash) "Omni Ninja crashed. " else "") + "Five files and a zip are ready" + drop.place?.let { " in $it" }.orEmpty() + "."
            val notification = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_steel_star)
                .setContentTitle("Debug drop is ready")
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(open(context, 0, Intent(context, MainActivity::class.java)))
                .setAutoCancel(true)
            if (Pathways(context).handoff.isOn) {
                for (handoff in Handoff.entries) notification.addAction(0, handoff.label, open(context, 1 + handoff.ordinal, handoff.share(context, drop)))
            }
            NotificationManagerCompat.from(context).notify(NOTIFICATION, notification.build())
        }

        /** For Code Red. A crash from before it brings no drop any more either. */
        suspend fun wipe(context: Context) {
            context.getSystemService(JobScheduler::class.java).cancel(JOB)
            context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE).edit { putLong(SEEN, System.currentTimeMillis()) }
            withContext(Dispatchers.IO) { CrashKeeper.forget(context) }
            // If a drop is being made right now, this waits for it, so that its notification goes, too.
            DebugDrop(context).erase()
            NotificationManagerCompat.from(context).cancel(NOTIFICATION)
        }

        private fun open(context: Context, number: Int, screen: Intent): PendingIntent =
            PendingIntent.getActivity(context, number, screen, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
}
