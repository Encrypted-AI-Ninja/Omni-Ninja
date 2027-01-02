package com.example.files

/**
 * One file in the plan. The user can change everything about it until the sorting starts.
 *
 * @property from its address
 * @property newName the name of the copy
 * @property project the name of the project, or null for the inbox
 * @property isPrivate true if anything in it points to a sensitive project. Such a file can't get into the folder of an ordinary one
 * @property secret what was found in it that must not lie around in the open. Such a file goes into the vault
 * @property notes what the user should know about it
 * @property mayMove true if Android lets this app take the original away
 */
data class Item(
    val from: String,
    val name: String,
    val size: Long,
    val kind: FileKind,
    val date: String,
    val newName: String = name,
    val project: String? = null,
    val isPrivate: Boolean = false,
    val secret: String? = null,
    val why: String = "",
    val notes: List<String> = emptyList(),
    val mayMove: Boolean = true,
    val isIn: Boolean = true,
)

/** What goes into one folder. */
class Group(val folder: String, val project: String?, val isPrivate: Boolean, val kind: FileKind, val date: String?, val items: List<Item>) {
    /** As it is read aloud. */
    val title: String
        get() = when {
            project != null -> "$project, $kind"
            isPrivate -> "Inbox to check, private, $kind"
            else -> "Inbox to check, $kind"
        }
}

/** What goes where. Nothing has happened yet. */
class Plan(val items: List<Item>, val projects: List<Project>) {
    /** Those that take part. */
    val chosen = items.filter { it.isIn && it.secret == null }

    /** Those that go into the vault. */
    val secrets = items.filter { it.isIn && it.secret != null }
    val leftOut = items.filterNot { it.isIn }

    /** What has to be looked at comes first, and then the newest. */
    val groups: List<Group> = chosen.groupBy(::folderOf).map { (folder, items) ->
        val first = items[0]
        val project = projectOf(first)
        Group(folder, project?.name, project == null && first.isPrivate, first.kind, first.date.takeIf { project != null }, items)
    }.sortedWith(compareByDescending<Group> { it.project == null }.thenByDescending { it.isPrivate }.thenByDescending { it.date.orEmpty() }.thenBy { it.folder })

    val bytes: Long get() = items.filter { it.isIn }.sumOf { it.size.coerceAtLeast(0) }

    /** Day, project and kind. What waits to be checked stands in one place and not in one for each day. */
    fun folderOf(item: Item): String {
        val project = projectOf(item)
        check(project == null || project.isSensitive || !item.isPrivate) { "a private file in an ordinary folder" }
        return when {
            project != null -> "${item.date}_${project.folder}_${item.kind}"
            item.isPrivate -> "${Projects.INBOX}-Private_${item.kind}"
            else -> "${Projects.INBOX}_${item.kind}"
        }
    }

    /** Null if it goes to the inbox, or if the user has deleted its project in the meantime. */
    private fun projectOf(item: Item) = projects.find { it.name == item.project }

    private fun with(addresses: Set<String>, change: (Item) -> Item) = Plan(items.map { if (it.from in addresses) change(it) else it }, projects)

    private fun with(item: Item, change: (Item) -> Item) = with(setOf(item.from), change)

    /**
     * Puts files into another project, or into the inbox with null. Private ones only go to a sensitive project or to the inbox: they
     * stay where they are if the user has not said before that they are not private.
     */
    fun put(items: List<Item>, project: Project?): Plan =
        with(items.filter { project == null || project.isSensitive || !it.isPrivate }.mapTo(HashSet()) { it.from }) { it.copy(project = project?.name, why = "You chose this.") }

    /** The user says that this file is not private, whatever stands in it. It goes to the inbox first. */
    fun isNotPrivate(item: Item) = with(item) { it.copy(isPrivate = false, project = null, why = "You said that it is not private.") }

    /** The user says that this is no secret. */
    fun isNoSecret(item: Item) = with(item) { it.copy(secret = null, why = "You said that it holds no secret. ${it.why}") }

    fun leaveOut(items: List<Item>, isOut: Boolean = true) = with(items.mapTo(HashSet()) { it.from }) { it.copy(isIn = !isOut) }

    fun rename(item: Item, name: String) = with(item) { it.copy(newName = tidyName(name)) }

    fun date(item: Item, day: String) = with(item) { it.copy(date = day) }

    /** What a file is can't be changed. Only screenshots and photos can look the same. */
    fun switchPicture(item: Item) = with(item) {
        it.copy(kind = when (it.kind) { FileKind.Photos -> FileKind.Screenshots; FileKind.Screenshots -> FileKind.Photos; else -> it.kind })
    }

    /** The same files with other projects. A file whose project is gone, or is not private enough for it any more, goes to the inbox. */
    fun withProjects(new: List<Project>): Plan = Plan(
        items.map { item -> if (new.any { it.name == item.project && (it.isSensitive || !item.isPrivate) }) item else item.copy(project = null) },
        new,
    )

    /** What is to be done, one after another, folder by folder. */
    fun errands(): List<Errand> =
        secrets.map { Errand(it.from, it.name, it.size, folder = "", newName = it.name, secret = it.secret) } +
            groups.flatMap { group -> group.items.map { Errand(it.from, it.name, it.size, group.folder, it.newName) } }
}
