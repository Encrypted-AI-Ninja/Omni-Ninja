package com.example.avatar

import android.app.ActivityManager
import android.content.Context
import android.os.PowerManager
import com.example.data.Saved
import com.example.voice.Sound
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** How the ninja finds the shapes for his mouth. */
enum class LipGear(val label: String, val about: String) {
    Auto("AUTO", "Takes the sharp ear on phones with plenty of memory, and the light one on the others and when the battery saver is on."),
    Neural("SHARP", "A small network hears 15 mouth shapes. Needs about two percent of one processor core."),
    Light("LIGHT", "Simple arithmetic finds 8 mouth shapes. For older phones and for an empty battery."),
}

/** Turns a voice into movements of the mouth. All of it happens on the phone. */
class LipSync(private val context: Context) {
    private val chosen = Saved.choice(context, "lip_gear", LipGear.Auto)

    val gear: LipGear
        get() = chosen.value.takeIf { it != LipGear.Auto } ?: if (isSmallPhone || isSavingPower) LipGear.Light else LipGear.Neural

    private val isSavingPower get() = context.getSystemService(PowerManager::class.java).isPowerSaveMode

    /** Up to 8 GB. Part of the memory belongs to the phone itself, so Android reports a little less. */
    private val isSmallPhone: Boolean by lazy {
        val memory = ActivityManager.MemoryInfo()
        val manager = context.getSystemService(ActivityManager::class.java)
        manager.getMemoryInfo(memory)
        manager.isLowRamDevice || memory.totalMem < 8_400_000_000
    }

    /** Listens to the whole sound before it plays. That takes about a hundredth of its length. */
    suspend fun hear(sound: Sound): LipTrack = withContext(Dispatchers.Default) {
        val model = if (gear == LipGear.Neural) model(context) else null
        if (model == null) return@withContext EightShapes.hear(sound)
        val events = mutableListOf<MouthEvent>()
        val detector = VisemeDetector(model, sound.rate, events::add)
        detector.push(sound.floats())
        detector.flush()
        Mouth(events)
    }

    companion object {
        private var model: VisemeModel? = null

        @Synchronized
        private fun model(context: Context): VisemeModel? = model ?: try {
            context.assets.open("ninja/visemes.bin").use { VisemeModel(it.readBytes()) }.also { model = it }
        } catch (_: IOException) {
            null
        }

        /** The ready-made timelines of the quips, by their names. Rhubarb made them while the app was built. */
        fun readyMade(context: Context, quip: String): LipTrack? {
            val cues = context.assets.open("ninja/quips.json").use { JSONObject(it.reader().readText()) }.optJSONArray(quip) ?: return null
            return CueTrack((0 until cues.length()).map { i -> cues.getJSONArray(i).let { MouthCue(it.getInt(0), MouthShape.valueOf(it.getString(1))) } })
        }
    }
}
