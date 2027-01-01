package com.example.debug

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.app.job.JobScheduler
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.annotation.RequiresApi
import com.example.BuildConfig
import com.example.data.Brain
import com.example.data.BrainKey
import com.example.data.Internet
import com.example.data.Pathways
import com.example.data.SavedSwitch
import com.example.data.SurvivalLog
import com.example.data.Vault
import com.example.ime.SavedKeyboardSettings
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/**
 * What a developer needs to know when something went wrong, in five pieces that fit into a chat with an AI. They tell which
 * secrets and texts there are, but never what they say.
 */
class DebugReports(private val context: Context, private val readLog: () -> List<String>) {
    class Report(val name: String, val text: String)

    suspend fun write(): List<Report> {
        val log = try {
            readLog()
        } catch (e: IOException) {
            listOf("The log of this phone could not be read: ${e.message}")
        }
        return listOf(
            report("01_Crash_And_ExitReason.txt", "WHY THE APP ENDED", ends()),
            report("02_Device_And_Hinge_State.txt", "THE PHONE", phone()),
            report("03_Workers_And_Vault_Events.txt", "WORKERS, PATHWAYS AND VAULT", workers() + part("LOG", log, WORKER_TAGS)),
            report("04_Keyboard_And_Overlay_UI.txt", "KEYBOARD AND FLOATING NINJA", screens() + part("LOG", log, SCREEN_TAGS)),
            report("05_Trimmed_Logcat_Tail.txt", "THE END OF THE LOG, ${if (isAllowed("READ_LOGS")) "OF ALL APPS" else "ONLY THIS APP'S LINES"}", Logcat.fold(log).takeLast(LONGEST_LOG)),
        )
    }

    private fun report(name: String, title: String, lines: List<String>) = Report(
        name,
        (listOf(title, "${context.packageName} ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}), ${time(System.currentTimeMillis())}", "") + lines)
            .joinToString("\n", postfix = "\n"),
    )

    private fun part(title: String, log: List<String>, tags: Set<String>): List<String> {
        val lines = log.filter { Logcat.tagOf(it) in tags }
        return listOf("", title) + Logcat.fold(lines).takeLast(LONGEST_PART).ifEmpty { listOf("Nothing.") }
    }

    // --- 01 ---

    private fun ends(): List<String> = buildList {
        add("THE LAST CRASH")
        add(CrashKeeper.last(context)?.trimEnd() ?: "None.")
        add("")
        add("ANDROID'S REASONS, NEWEST FIRST")
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            add("Android only keeps them since Android 11.")
        } else {
            val ends = ends(context, MOST_ENDS)
            if (ends.isEmpty()) add("None.")
            for (end in ends) addAll(describe(end))
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun describe(end: ApplicationExitInfo): List<String> = buildList {
        add("${time(end.timestamp)}  ${nameOf(end.reason)}, status ${end.status}, importance ${end.importance}, memory ${end.rss / 1024} MB, ${end.processName}")
        end.description?.takeIf { it.isNotBlank() }?.let { add("    $it") }
        // For a frozen app this says what each of its threads was doing. After a native crash it is not text.
        if (end.reason == ApplicationExitInfo.REASON_ANR) {
            try {
                end.traceInputStream?.bufferedReader()?.use { reader -> addAll(reader.lineSequence().take(LONGEST_TRACE).map { "    $it" }) }
            } catch (e: IOException) {
                add("    Its trace could not be read: ${e.message}")
            }
        }
    }

    // --- 02 ---

    private suspend fun phone(): List<String> = buildList {
        add("${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE}), Android ${Build.VERSION.RELEASE}, SDK ${Build.VERSION.SDK_INT}")
        add("Security patch: ${Build.VERSION.SECURITY_PATCH}")
        add("Processor: ${Build.SUPPORTED_ABIS.joinToString()}")
        val memory = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        add("Memory: ${memory.totalMem / MB} MB, free ${memory.availMem / MB} MB${if (memory.lowMemory) ", RUNNING LOW" else ""}")
        val storage = StatFs(Environment.getDataDirectory().path)
        add("Storage: free ${storage.availableBytes / MB} MB of ${storage.totalBytes / MB} MB")
        add("Battery: ${context.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)}%")
        add("Battery saver: ${onOff(context.getSystemService(PowerManager::class.java).isPowerSaveMode)}")
        add("Network: ${if (Internet(context).isReachable) "up" else "down"}")
        add("")
        val screen = context.resources.configuration
        val metrics = context.resources.displayMetrics
        add("Screen: ${metrics.widthPixels} x ${metrics.heightPixels} pixels, ${metrics.densityDpi} dpi")
        add("Window: ${screen.screenWidthDp} x ${screen.screenHeightDp} dp, text size ${screen.fontScale}")
        add("Hinge: ${hinge()}")
    }

    private suspend fun hinge(): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return "none that Android knows"
        val sensors = context.getSystemService(SensorManager::class.java)
        val sensor = sensors.getDefaultSensor(Sensor.TYPE_HINGE_ANGLE) ?: return "none"
        val angle = withTimeoutOrNull(HINGE_PATIENCE) { sensors.read(sensor) } ?: return "there, but it does not answer"
        return "open at ${angle.toInt()} degrees"
    }

    private suspend fun SensorManager.read(sensor: Sensor): Float = suspendCancellableCoroutine { waiting ->
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                unregisterListener(this)
                if (waiting.isActive) waiting.resume(event.values[0])
            }

            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
        }
        waiting.invokeOnCancellation { unregisterListener(listener) }
        registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
    }

    // --- 03 ---

    private suspend fun workers(): List<String> = buildList {
        val pathways = Pathways(context)
        add("A, cloud: ${onOff(pathways.cloud.isOn)}, ${pathways.team.label}")
        add("B, handoff: ${onOff(pathways.handoff.isOn)}")
        add("C, on-device AI: ${onOff(pathways.local.isOn)}")
        add("D, blackout: ${onOff(pathways.blackout.isOn)}")
        add("Offline mode: ${onOff(SavedSwitch.offlineMode(context).isOn)}")
        add("Privacy switch: ${onOff(SavedSwitch.privacy(context).isOn)}")
        add("")
        add("Vault key guarded by: ${Vault(context).protection()?.name ?: "nothing yet"}")
        for (brain in Brain.entries) add("${brain.agent} (${brain.maker}) key: ${if (BrainKey(context, brain).isSaved.first()) "saved" else "none"}")
        val survival = SurvivalLog(context).all.first()
        add("Survival log: ${survival.size} ${if (survival.size == 1) "entry" else "entries"}")
        for (entry in survival.take(MOST_ENDS)) add("    ${time(entry.time)}  ${entry.kind}")
        add("")
        val jobs = context.getSystemService(JobScheduler::class.java).allPendingJobs
        add("Waiting jobs: ${jobs.joinToString { it.service.shortClassName }.ifEmpty { "none" }}")
        add("Running services: ${services().joinToString().ifEmpty { "none" }}")
    }

    /** Android only names the ones of this app, which is what we want. */
    @Suppress("DEPRECATION")
    private fun services() = context.getSystemService(ActivityManager::class.java).getRunningServices(MOST_ENDS).map { it.service.shortClassName }

    // --- 04 ---

    private fun screens(): List<String> = buildList {
        val keyboards = context.getSystemService(InputMethodManager::class.java)
        val isEnabled = keyboards.enabledInputMethodList.any { it.packageName == context.packageName }
        val isChosen = Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD).orEmpty().startsWith("${context.packageName}/")
        add("Ninja Seek: ${if (isEnabled) "switched on" else "switched off"}, ${if (isChosen) "in use" else "not in use"}")
        // Only looks and switches. The user's own words are not among them.
        add(SavedKeyboardSettings(context).now.toString().removePrefix("KeyboardSettings").trim('(', ')').replace(Regex(", (?=\\w+=)"), "\n"))
        add("")
        add("Floating ninja may be on top: ${if (Settings.canDrawOverlays(context)) "yes" else "no"}")
        add("Floating ninja muted: ${onOff(SavedSwitch.ninjaMuted(context).isOn)}")
        add("Screen shield: ${onOff(SavedSwitch.screenShield(context).isOn)}")
        for (permission in PERMISSIONS) add("$permission: ${if (isAllowed(permission)) "allowed" else "not allowed"}")
    }

    private fun isAllowed(permission: String) = context.checkSelfPermission("android.permission.$permission") == PackageManager.PERMISSION_GRANTED

    private fun onOff(isOn: Boolean) = if (isOn) "on" else "off"

    private fun time(millis: Long) = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(millis))

    companion object {
        /** The last ends of this app, newest first. */
        @RequiresApi(Build.VERSION_CODES.R)
        fun ends(context: Context, most: Int): List<ApplicationExitInfo> =
            context.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(context.packageName, 0, most)
                .sortedByDescending { it.timestamp }

        @RequiresApi(Build.VERSION_CODES.R)
        private fun nameOf(reason: Int): String = NAMES.getOrElse(reason) { "REASON $reason" }

        /** In the order of Android's numbers, from REASON_UNKNOWN on. */
        private val NAMES = listOf(
            "UNKNOWN", "EXIT_SELF", "SIGNALED", "LOW_MEMORY", "CRASH", "CRASH_NATIVE", "ANR", "INITIALIZATION_FAILURE", "PERMISSION_CHANGE",
            "EXCESSIVE_RESOURCE_USAGE", "USER_REQUESTED", "USER_STOPPED", "DEPENDENCY_DIED", "OTHER", "FREEZER", "PACKAGE_STATE_CHANGE",
            "PACKAGE_UPDATED", "MEMORY_LIMITER", "ANOMALY",
        )

        private val WORKER_TAGS = setOf(
            "Vault", "Claude", "Gemini", "RoninDebugChopper", "DropFolders", "JobScheduler", "JobServiceEngine", "SQLiteLog", "SQLiteDatabase", "Room",
            "MlKit", "AICore", "KeyStore", "AndroidKeyStore", "SpeechRecognizer", "WearableSensorManager",
        )
        private val SCREEN_TAGS = setOf(
            "InputMethodService", "InputMethodManager", "ImeTracker", "InsetsController", "InsetsSourceConsumer", "ViewRootImpl", "Choreographer",
            "WindowManager", "WindowOnBackDispatcher", "Compose", "ComposeInternal", "HWUI", "OpenGLRenderer", "Surface", "SurfaceView", "TextureView",
            "MediaPlayer", "TextToSpeech", "AutofillManager", "InlineSuggestionsSession", "InputConnectionWrapper", "RemoteInputConnectionImpl",
        )
        private val PERMISSIONS = listOf("RECORD_AUDIO", "POST_NOTIFICATIONS", "READ_LOGS")
        private const val MB = 1024 * 1024
        private const val MOST_ENDS = 10

        /** In lines. */
        private const val LONGEST_TRACE = 400
        private const val LONGEST_PART = 400
        private const val LONGEST_LOG = 1_500

        /** In milliseconds. */
        private const val HINGE_PATIENCE = 1_000L
    }
}
