package com.example.files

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
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.R
import com.example.data.Saved
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Looks into Downloads a few times a day while the radar is on, and says it without any sound when too many files lie around. */
class RadarWatcher : JobService() {
    private val scope = MainScope()

    override fun onStartJob(job: JobParameters): Boolean {
        scope.launch {
            look(this@RadarWatcher)
            jobFinished(job, false)
        }
        return true
    }

    override fun onStopJob(job: JobParameters) = false

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }

    companion object {
        private const val JOB = 63
        private const val NOTIFICATION = 63
        private const val CHANNEL = "downloads_radar"

        /** In milliseconds. */
        private const val HOW_OFTEN = 6 * 3_600_000L

        /** How many more files it takes to say it again. */
        private const val MORE = 10

        /** How many files there were when it was said last. */
        private fun said(context: Context) = Saved.number(context, "downloads_said", 0)

        /** Starts or stops the watch, as the user wants it. Called at each start of the app, because Android forgets it with a restart of the phone. */
        fun follow(context: Context) {
            val jobs = context.getSystemService(JobScheduler::class.java)
            val isPlanned = jobs.allPendingJobs.any { it.id == JOB }
            if (!Radar(context).watches.isOn) {
                if (isPlanned) jobs.cancel(JOB)
                NotificationManagerCompat.from(context).cancel(NOTIFICATION)
                said(context).value = 0
            } else if (!isPlanned) {
                jobs.schedule(JobInfo.Builder(JOB, ComponentName(context, RadarWatcher::class.java)).setPeriodic(HOW_OFTEN).build())
            }
        }

        /** Once for each pile: it says nothing more until the pile has grown a good deal, or was sorted. */
        internal suspend fun look(context: Context) {
            val said = said(context)
            val pile = Radar(context).pile()
            if (pile == null) {
                said.value = 0
                NotificationManagerCompat.from(context).cancel(NOTIFICATION)
            } else if (said.value == 0 || pile >= said.value + MORE) {
                said.value = pile
                show(context, pile)
            }
        }

        private fun show(context: Context, pile: Int) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && ActivityCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, "Downloads radar", NotificationManager.IMPORTANCE_LOW))
            }
            val page = PendingIntent.getActivity(context, NOTIFICATION, OrganizerActivity.forDownloads(context).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            NotificationManagerCompat.from(context).notify(
                NOTIFICATION,
                NotificationCompat.Builder(context, CHANNEL)
                    .setSmallIcon(R.drawable.ic_steel_star)
                    .setContentTitle("$pile files wait in Downloads")
                    .setContentText("Tap, and I show you where each of them belongs.")
                    .setPriority(NotificationCompat.PRIORITY_LOW)
                    .setContentIntent(page)
                    .setAutoCancel(true)
                    .build(),
            )
        }
    }
}
