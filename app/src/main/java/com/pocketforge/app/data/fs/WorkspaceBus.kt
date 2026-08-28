package com.pocketforge.app.data.fs

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Single shared workspace filesystem bus (spec §10).
 *
 * The Terminal, File Manager, Editor, Agent tools, ZIP/Git operations and the
 * build runner ALL mutate the same filesDir/workspace tree. Every mutation bumps
 * [revision]; observers (File Explorer, Home dashboard, Search) re-scan when it
 * changes. This is what makes `mkdir test` in the terminal instantly visible in
 * the File Manager and vice-versa — there is exactly ONE filesystem.
 */
object WorkspaceBus {

    private val _revision = MutableStateFlow(0L)
    val revision: StateFlow<Long> = _revision

    /** Called by any component after creating/moving/deleting workspace files. */
    fun bump() {
        _revision.value = _revision.value + 1
    }
}
