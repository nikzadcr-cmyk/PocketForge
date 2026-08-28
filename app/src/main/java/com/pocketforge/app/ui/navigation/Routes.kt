package com.pocketforge.app.ui.navigation

import com.pocketforge.app.R

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.runtime.Immutable

/**
 * Navigation routes (spec §8, v1.2.0):
 * Home, AI Workspace (unified chat/agent/plan), Projects, Workspace(Editor),
 * Terminal, Search, Git, Settings, Command Palette.
 */
object Routes {
    const val HOME = "home"
    const val PROJECTS = "projects"
    const val WORKSPACE = "workspace/{projectId}"
    const val AI = "ai?conversationId={conversationId}&projectId={projectId}&mode={mode}"
    const val TERMINAL = "terminal?projectId={projectId}"
    const val SEARCH = "search?projectId={projectId}"
    const val GIT = "git?projectId={projectId}"
    const val SETTINGS = "settings"
    const val COMMAND_PALETTE = "command_palette?projectId={projectId}"

    fun workspace(projectId: Long) = "workspace/$projectId"
    fun ai(conversationId: Long? = null, projectId: Long? = null, mode: String? = null) =
        "ai?conversationId=${conversationId ?: -1L}&projectId=${projectId ?: -1L}&mode=${mode ?: "chat"}"
    fun terminal(projectId: Long?) = "terminal?projectId=${projectId ?: -1L}"
    fun search(projectId: Long?) = "search?projectId=${projectId ?: -1L}"
    fun git(projectId: Long?) = "git?projectId=${projectId ?: -1L}"
    fun palette(projectId: Long?) = "command_palette?projectId=${projectId ?: -1L}"
}

@Immutable
data class Destination(
    val route: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val labelRes: Int,
)

/** Simplified bottom bar (spec §19): Chat & Agent live INSIDE the AI Workspace. */
object BottomDestinations {
    val items = listOf(
        Destination(Routes.HOME, Icons.Outlined.Home, R.string.nav_home),
        Destination(Routes.AI.replace("?conversationId={conversationId}&projectId={projectId}&mode={mode}", ""), Icons.AutoMirrored.Outlined.Chat, R.string.nav_ai),
        Destination(Routes.PROJECTS, Icons.Outlined.Code, R.string.nav_projects),
        Destination(Routes.TERMINAL.replace("?projectId={projectId}", ""), Icons.Outlined.Terminal, R.string.nav_terminal),
        Destination(Routes.SETTINGS, Icons.Outlined.MoreHoriz, R.string.nav_more),
    )
}
