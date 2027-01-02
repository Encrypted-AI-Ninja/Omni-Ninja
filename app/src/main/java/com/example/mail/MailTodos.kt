package com.example.mail

import android.content.Context
import com.example.data.SecretList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** What the user has to do because of their emails. Kept in the vault, and only what the user wanted to keep. */
class MailTodos(context: Context) {
    private val saved = SecretList(context, "mail_todos")

    /** Newest first. */
    val all: Flow<List<Todo>> = saved.all.map { lines -> lines.map { Todo(it.drop(1), it.startsWith(DONE)) } }

    /** Returns false when the phone could not save it. */
    suspend fun keep(new: List<Todo>): Boolean = saved.change { old ->
        val lines = new.map { (if (it.isDone) DONE else OPEN) + it.words }
        (lines + old.filter { line -> lines.none { it.drop(1) == line.drop(1) } }).take(MOST)
    }

    suspend fun toggle(todo: Todo) = saved.change { lines -> lines.map { if (it.drop(1) == todo.words) (if (it.startsWith(DONE)) OPEN else DONE) + todo.words else it } }

    suspend fun clearDone() = saved.change { lines -> lines.filterNot { it.startsWith(DONE) } }

    private companion object {
        const val DONE = "x"
        const val OPEN = "-"
        const val MOST = 100
    }
}
