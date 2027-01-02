package com.example.claims

import android.content.Context
import com.example.data.Cabinet
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Where a claim stands. */
enum class Status(val label: String) {
    Preparing("Getting it ready"),
    Waiting("Sent, waiting for them"),
    NeedsMore("They need something from me"),
    Approved("Approved"),
    Denied("Denied"),
    Appealing("I am appealing"),
    Closed("Closed"),
    ;

    val isOver get() = this == Closed
}

/**
 * One thing to do in a claim, or something to wait for.
 *
 * @property day until when, or null
 * @property done the day on which it was done, or null
 * @property about what helps with it, or null
 * @property after the key of the letter from which the last day for this one is counted
 * @property within how many days there are then
 */
data class Step(
    val id: String,
    val name: String,
    val day: Day? = null,
    val done: Day? = null,
    val about: String? = null,
    val daysBefore: Int = 7,
    val key: String? = null,
    val after: String? = null,
    val within: Int = 0,
) {
    internal fun toJson(): JSONObject = JSONObject().put("id", id).put("name", name).put("day", day?.toString()).put("done", done?.toString()).put("about", about)
        .put("before", daysBefore).put("key", key).put("after", after).put("within", within)

    companion object {
        /** In letters. */
        const val LONGEST = 200

        fun newId(): String = UUID.randomUUID().toString()

        internal fun of(json: JSONObject): Step = json.run {
            Step(
                getString("id"), getString("name"), Day.parse(optString("day")), Day.parse(optString("done")), text("about"), optInt("before", 7), text("key"), text("after"), optInt("within"),
            )
        }

        private fun JSONObject.text(name: String): String? = if (isNull(name)) null else optString(name).takeIf { it.isNotEmpty() }
    }
}

/** Something that happened, or that the user wants to remember. */
data class Event(val day: Day, val text: String)

/** A claim with an insurer or an office. */
data class Claim(
    val id: String,
    val name: String,
    val office: String = "",
    val number: String = "",
    val phone: String = "",
    val status: Status = Status.Preparing,
    val steps: List<Step> = emptyList(),
    val notes: String = "",
    /** Oldest first. */
    val history: List<Event> = emptyList(),
) {
    /** What is still to do, with the nearest day first. */
    val open get() = steps.filter { it.done == null }.sortedBy { it.day ?: Day(Int.MAX_VALUE) }

    val share get() = steps.count { it.done != null } to steps.size

    fun happened(day: Day, text: String) = copy(history = (history + Event(day, text.trim().take(LONGEST_EVENT))).takeLast(MOST_EVENTS))

    fun with(step: Step): Claim = if (steps.any { it.id == step.id }) copy(steps = steps.map { if (it.id == step.id) step else it }) else copy(steps = (steps + step.copy(name = step.name.trim().take(Step.LONGEST))).take(MOST_STEPS))

    /** Ticks a step or takes the tick away again. */
    fun tick(step: Step, day: Day): Claim = if (step.done == null) with(step.copy(done = day)).happened(day, "Done: ${step.name}") else with(step.copy(done = null))

    fun moveTo(new: Status, day: Day): Claim = if (new == status) this else copy(status = new).happened(day, "Now: ${new.label}")

    /**
     * Steps whose last day counts from a letter that has come by now. Which day that is depends on the date on the letter, so the user
     * is asked for it. It is never set by itself. A no counts as a letter, whether its step has a tick or not.
     */
    val waiting: List<Step>
        get() = steps.filter { step -> step.after != null && step.day == null && step.done == null && (steps.any { it.key == step.after && it.done != null } || step.after == "letter" && status == Status.Denied) }

    fun toJson(): String = JSONObject().put("id", id).put("name", name).put("office", office).put("number", number).put("phone", phone).put("status", status.name).put("notes", notes)
        .put("steps", JSONArray(steps.map { it.toJson() }))
        .put("history", JSONArray(history.map { JSONObject().put("day", it.day.toString()).put("text", it.text) })).toString()

    companion object {
        const val LONGEST_NOTES = 20_000
        /** In letters: some minutes of talking. */
        const val LONGEST_EVENT = 6_000
        private const val MOST_EVENTS = 500
        private const val MOST_STEPS = 100

        fun newId(): String = UUID.randomUUID().toString()

        fun of(json: String): Claim? = try {
            JSONObject(json).run {
                Claim(
                    getString("id"), getString("name"), optString("office"), optString("number"), optString("phone"), Status.entries.find { it.name == optString("status") } ?: Status.Preparing,
                    getJSONArray("steps").let { all -> List(all.length()) { Step.of(all.getJSONObject(it)) } }, optString("notes"),
                    getJSONArray("history").let { all -> List(all.length()) { all.getJSONObject(it) }.mapNotNull { one -> Day.parse(one.optString("day"))?.let { Event(it, one.optString("text")) } } },
                )
            }
        } catch (_: JSONException) {
            null
        }
    }
}

/** The user's claims, encrypted. Every change sets the reminders again. */
class Claims(private val context: Context) {
    private val pages = Cabinet(context, "claims")

    /** In the order of their names. */
    val all: Flow<List<Claim>> = pages.all.map { all -> all.values.mapNotNull { page -> page.lines.firstOrNull()?.let(Claim::of) }.sortedBy { it.name.lowercase() } }

    /** How many claims are there that can't be read any more. */
    val damaged: Flow<Int> = pages.all.map { all -> all.values.count { page -> page.lines.firstOrNull()?.let(Claim::of) == null } }

    /** Adds the claim, or replaces the one with the same id. Returns false if the phone could not save it. */
    suspend fun save(claim: Claim): Boolean = change { desk ->
        desk[claim.id] = listOf(
            claim.copy(name = claim.name.trim().take(Bill.LONGEST), office = claim.office.trim().take(Bill.LONGEST), number = claim.number.trim().take(60), phone = claim.phone.trim().take(40), notes = claim.notes.take(Claim.LONGEST_NOTES)).toJson(),
        )
    }

    /** Changes the claim as it is saved now, so that nothing gets lost when it is open twice. */
    suspend fun change(id: String, change: (Claim) -> Claim): Boolean = change { desk -> desk[id].firstOrNull()?.let(Claim::of)?.let { desk[id] = listOf(change(it).toJson()) } }

    suspend fun delete(id: String): Boolean = change { desk -> desk[id] = emptyList() }

    private suspend fun change(change: (Cabinet.Desk) -> Unit) = pages.change(change).also { Reminders.plan(context) }
}
