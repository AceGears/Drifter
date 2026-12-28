package com.acegears.drifter.core.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable

/**
 * A small navigation history owned by one mode. Each of the four modes has its own, so
 * switching modes never disturbs where the user was in another, and the history is restored
 * after the process is recreated. Routes are plain strings so they can be saved.
 */
@Stable
class BackStack(initial: List<String>) {
    private val entries = mutableStateListOf<String>().apply { addAll(initial.ifEmpty { listOf("") }) }

    val current: String get() = entries.last()
    val depth: Int get() = entries.size

    fun push(route: String) {
        if (entries.last() != route) entries.add(route)
    }

    /** Removes the top route. Returns it, or null when already at the root. */
    fun pop(): String? = if (entries.size > 1) entries.removeAt(entries.lastIndex) else null

    fun snapshot(): List<String> = entries.toList()

    companion object {
        val Saver: Saver<BackStack, Any> = listSaver(save = { it.snapshot() }, restore = { BackStack(it) })
    }
}

@Composable
fun rememberBackStack(root: String): BackStack = rememberSaveable(saver = BackStack.Saver) { BackStack(listOf(root)) }
