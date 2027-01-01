package com.example.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest

/** Who works in the cloud. @property only the one brain that gets everything, or null for the whole team */
enum class Team(val label: String, val only: Brain?) {
    TagTeam("TAG-TEAM", null),
    GeminiOnly("CYPHER ONLY", Brain.Gemini),
    ClaudeOnly("SUGARTAINT ONLY", Brain.Claude),
    OpenAiOnly("VECTOR ONLY", Brain.OpenAi),
    CustomOnly("SLOT 4 ONLY", Brain.Custom),
}

/** Why nothing may go to the cloud right now. */
enum class CloudStop(val reason: String) {
    Incognito("The incognito shield is up"),
    OfflineMode("Offline mode is on"),
    SwitchedOff("The cloud pathway is off"),
}

/** The ways in which the app gets its work done. The user switches each of them on or off by itself. */
class Pathways(context: Context) {
    private val saved = context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE)
    private val offlineMode = SavedSwitch.offlineMode(context)
    private val incognito = SavedSwitch.incognito(context)

    /** Pathway A: the AIs in the cloud. */
    val cloud = SavedSwitch(context, "pathway_cloud", isOnAtFirst = true)

    /** Pathway B: files and questions go to other apps on this phone, without any key. */
    val handoff = SavedSwitch(context, "pathway_handoff", isOnAtFirst = true)

    /** Pathway C: the AI on the phone itself. */
    val local = SavedSwitch(context, "pathway_local")

    /** Pathway D: what the app does when the network is gone. Costs nothing, so it is ready before it is needed. */
    val blackout = SavedSwitch(context, "pathway_blackout", isOnAtFirst = true)

    var team: Team
        get() = saved.getString(TEAM, null).let { name -> Team.entries.find { it.name == name } } ?: Team.TagTeam
        set(value) = saved.edit { putString(TEAM, value.name) }

    /** Starts with the team of now. */
    val teams: Flow<Team> = saved.changes().map { team }.distinctUntilChanged()

    /** Null while the way to the cloud is open. */
    val cloudStop: CloudStop?
        get() = when {
            incognito.isOn -> CloudStop.Incognito
            offlineMode.isOn -> CloudStop.OfflineMode
            !cloud.isOn -> CloudStop.SwitchedOff
            else -> null
        }

    /** Starts with what is true now. */
    val cloudStops: Flow<CloudStop?> = saved.changes().map { cloudStop }.distinctUntilChanged()

    /** Does the work only while the way to the cloud is open. Closing it cancels work that is still running. Returns null in both cases. */
    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun <T : Any> whileCloudIsOpen(work: suspend () -> T): T? =
        cloudStops.mapLatest { stop -> if (stop == null) work() else null }.first()

    private companion object {
        const val TEAM = "cloud_team"
    }
}
