package com.example.files

import android.content.Context
import com.example.data.SecretList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Something the user works on, with the words that point to it.
 *
 * @property isSensitive what belongs to it never shares a folder with anything else, and no brain in the cloud is asked about it
 * @property isTopic a wide field such as Medical. It steps back where a sensitive project with a name of its own fits as well: a claim
 *   at an insurer is full of medical words
 */
data class Project(val name: String, val words: List<String>, val isSensitive: Boolean, val isTopic: Boolean = false) {
    /** Its name as a part of a folder's name. */
    val folder: String get() = folderOf(name)

    fun toJson(): String = JSONObject().put("name", name).put("words", JSONArray(words)).put("sensitive", isSensitive).put("topic", isTopic).toString()

    companion object {
        fun of(json: String): Project? = try {
            JSONObject(json).run { Project(getString("name"), getJSONArray("words").let { words -> List(words.length(), words::getString) }, getBoolean("sensitive"), optBoolean("topic")) }
        } catch (_: JSONException) {
            null
        }

        fun folderOf(name: String) = name.replace(Regex("[^\\p{L}\\p{N}]+"), "-").trim('-')
    }
}

/** The user's projects, encrypted in the vault. Until the user changes them, they are the built-in ones. */
class Projects(context: Context) {
    private val saved = SecretList(context, "organizer_projects")

    val all: Flow<List<Project>> = saved.all.map { list -> list.mapNotNull(Project::of).ifEmpty { BUILT_IN } }

    suspend fun now(): List<Project> = all.first()

    /** Puts a project in the place of an old one, or at the end. Returns what is wrong with it, or null if it is saved. */
    suspend fun save(new: Project, old: Project? = null): String? {
        val others = now().filterNot { it.name == old?.name }
        val name = new.name.trim()
        return when {
            Project.folderOf(name).isEmpty() -> "Give it a name first."
            Project.folderOf(name).length > 40 -> "That name is too long for a folder."
            Project.folderOf(name).startsWith(INBOX, ignoreCase = true) -> "That name is taken by the inbox."
            others.any { it.folder.equals(Project.folderOf(name), ignoreCase = true) } -> "You already have a project with that name."
            new.words.none { it.isNotBlank() } -> "Give it at least one word that points to it."
            else -> {
                val clean = new.copy(name = name, words = new.words.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() })
                if (change { list -> if (list.any { it.name == old?.name }) list.map { if (it.name == old?.name) clean else it } else list + clean }) null else NOT_SAVED
            }
        }
    }

    suspend fun delete(project: Project): String? = if (change { list -> list.filterNot { it.name == project.name } }) null else NOT_SAVED

    /** Adds the built-in ones that are gone. The user's own stay as they are. */
    suspend fun bringBack(): String? = if (change { list -> list + BUILT_IN.filter { one -> list.none { it.folder.equals(one.folder, ignoreCase = true) } } }) null else NOT_SAVED

    private suspend fun change(change: (List<Project>) -> List<Project>) = saved.change { list -> change(list.mapNotNull(Project::of).ifEmpty { BUILT_IN }).map(Project::toJson) }

    companion object {
        /** For what fits nowhere, and for what fits in two places. */
        const val INBOX = "Inbox-to-check"
        private const val NOT_SAVED = "This phone could not save it."

        val BUILT_IN = listOf(
            Project("Aflac", listOf("aflac"), isSensitive = true),
            Project("Travelers", listOf("travelers", "travelers insurance", "travelers indemnity"), isSensitive = true),
            Project("SSA", listOf("ssa", "social security", "ssdi", "ssi", "disability determination", "disability benefits"), isSensitive = true),
            Project(
                "Medical",
                listOf(
                    "medical", "medication", "diagnosis", "diagnosed", "prescription", "physician", "hospital", "clinic", "pharmacy", "radiology", "mri", "ct scan", "lab results", "blood test",
                    "patient name", "patient id", "visit summary", "surgery", "mychart", "cardiology", "neurology", "doctor visit", "doctor's note",
                ),
                isSensitive = true, isTopic = true,
            ),
            Project("Blood Eagle Viking", listOf("blood eagle", "viking"), isSensitive = false),
            Project("Dinosaur", listOf("dinosaur", "dino", "t rex", "trex", "triceratops", "velociraptor", "jurassic"), isSensitive = false),
            Project("Crew Golf", listOf("crew golf", "bigfoot", "squirrel", "hamster", "raccoon"), isSensitive = false),
        )
    }
}

/**
 * Where a file belongs, and why.
 *
 * @property project null if it is not clear. Then it goes to the inbox: nothing in here is ever guessed
 * @property isPrivate true if anything in it points to a sensitive project, even if it is not clear to which one
 */
class Verdict(val project: Project?, val isPrivate: Boolean, val why: String)

/** The second wall: which project a file belongs to, by its name and by the words in it. */
class Rules(private val projects: List<Project>) {
    /** @param text the words in the file, or null if they could not be read */
    fun judge(name: String, text: String?): Verdict {
        val byName = projects.filter { it.isIn(name, isName = true) }
        val byText = if (text.isNullOrBlank()) emptyList() else plain(text).let { words -> projects.filter { it.isIn(words) } }
        // Whatever else it fits: once something sensitive is in it, it goes there and nowhere else.
        val sensitive = byName.filter { it.isSensitive }.ifEmpty { byText.filter { it.isSensitive } }
        val fits = sensitive.filterNot { it.isTopic }.ifEmpty { sensitive }.ifEmpty { byName }.ifEmpty { byText }
        val one = fits.singleOrNull()
        return Verdict(
            one,
            isPrivate = sensitive.isNotEmpty(),
            why = when {
                fits.isEmpty() -> "Nothing in it points to a project."
                one == null -> "It fits ${fits.joinToString(" and ") { it.name }}."
                one in byName -> "Its name points to ${one.name}."
                else -> "The words in it point to ${one.name}."
            },
        )
    }

    private fun Project.isIn(name: String, isName: Boolean): Boolean {
        val words = plain(name.replace(Regex("(?<=\\p{Ll})(?=\\p{Lu})|(?<=\\p{Lu})(?=\\p{Lu}\\p{Ll})|(?<=\\p{L})(?=\\p{N})|(?<=\\p{N})(?=\\p{L})"), " "))
        val glued = words.replace(" ", "")
        // In names, people write words together. Short ones are parts of other words: "ssa" is in "message".
        return isIn(words) || isName && this.words.map { plain(it).replace(" ", "") }.any { it.length >= GLUED && it in glued }
    }

    private fun Project.isIn(plain: String) = words.map(::plain).any { it.isNotBlank() && (it in plain || "${it.trimEnd()}s " in plain) }

    private companion object {
        const val GLUED = 5

        /** Small letters with one space around each word. */
        fun plain(text: String) = " " + text.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim() + " "
    }
}
