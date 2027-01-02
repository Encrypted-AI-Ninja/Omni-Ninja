package com.example.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.Saved
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

/** [start] is where the scene begins in its clip, in milliseconds. The built-in clips have a full picture there, so a jump is exact. */
class Scene(val start: Int, val button: String, val title: String, val story: String)

/** One film of the reel. */
class Clip(val title: String, val source: Uri, val scenes: List<Scene>, val isOwn: Boolean)

/**
 * All films of the ninja, one after the other. The ones that come with the app stand in assets/ninja/reel.json: a new film needs only
 * its file in res/raw and an entry there. The user can add films of their own, which stay where they are on the phone.
 */
class Reel(private val context: Context) {
    private val own = Saved.text(context, "own_clips", "[]")

    val clips: List<Clip> get() = builtIn + read(own.value)

    /** Starts with the clips of now. */
    val changes: Flow<List<Clip>> = own.changes.map { builtIn + read(it) }

    private val builtIn: List<Clip> by lazy(::readBuiltIn)

    @SuppressLint("DiscouragedApi") // The names come from the list in the assets.
    private fun readBuiltIn(): List<Clip> {
        val list = JSONArray(context.assets.open("ninja/reel.json").use { it.reader().readText() })
        return list.objects().map { clip ->
            val file = context.resources.getIdentifier(clip.getString("file"), "raw", context.packageName)
            val scenes = clip.getJSONArray("scenes").objects().map { Scene(it.getInt("start"), it.getString("button"), it.getString("title"), it.getString("story")) }
            Clip(clip.getString("title"), Uri.parse("android.resource://${context.packageName}/$file"), scenes, isOwn = false)
        }
    }

    private fun read(text: String) = JSONArray(text).objects().map { clip ->
        val title = clip.getString("title")
        Clip(title, Uri.parse(clip.getString("uri")), listOf(Scene(0, "FROM THE TOP", title, "Your own clip.")), isOwn = true)
    }

    /** Returns false if the phone does not let the app read the film later on. */
    fun add(film: Uri): Boolean {
        try {
            context.contentResolver.takePersistableUriPermission(film, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            return false
        }
        val name = context.contentResolver.query(film, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        val title = name?.substringBeforeLast('.')?.replace('_', ' ')?.trim().orEmpty().ifEmpty { "MY CLIP" }.uppercase().take(40)
        val list = JSONArray(own.value)
        if (list.objects().none { it.getString("uri") == film.toString() }) own.value = list.put(JSONObject().put("uri", "$film").put("title", title)).toString()
        return true
    }

    /** Takes a film of the user out of the reel. The file itself stays. */
    fun remove(clip: Clip) {
        own.value = JSONArray(JSONArray(own.value).objects().filter { it.getString("uri") != clip.source.toString() }).toString()
        try {
            context.contentResolver.releasePersistableUriPermission(clip.source, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            // It was gone already.
        }
    }
}

internal fun JSONArray.objects(): List<JSONObject> = List(length()) { getJSONObject(it) }
