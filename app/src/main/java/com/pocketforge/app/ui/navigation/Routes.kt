package com.pocketforge.app.ui.navigation

import com.pocketforge.app.R

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.runtime.Immutable

/** Navigation routes (spec §8): Home, Projects, Workspace(Editor), Chat, Agent, Terminal, Search, Git, Settings. */
object Routes {
    const val HOME = "home"
    const val PROJECTS = "projects"
    const val WORKSPACE = "workspace/{projectId}"
    const val CHAT = "chat?conversationId={conversationId}&projectId={projectId}"
    const val AGENT = "agent?projectId={projectId}"
    const val TERMINAL = "terminal?projectId={projectId}"
    const val SEARCH = "search?projectId={projectId}"
    const val GIT = "git?projectId={projectId}"
    const val SETTINGS = "settings"
    const val COMMAND_PALETTE = "command_palette?projectId={projectId}"

    fun workspace(projectId: Long) = "workspace/$projectId"
    fun chat(conversationId: Long? = null, projectId: Long? = null) =
        "chat?conversationId=${conversationId ?: -1L}&projectId=${projectId ?: -1L}"
    fun agent(projectId: Long?) = "agent?projectId=${projectId ?: -1L}"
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

object BottomDestinations {
    val items = listOf(
        Destination(Routes.HOME, Icons.Outlined.Home, R.string.nav_home),
        Destination(Routes.PROJECTS, Icons.Outlined.Code, R.string.nav_projects),
        Destination(Routes.CHAT.replace("?conversationId={conversationId}&projectId={projectId}", ""), Icons.AutoMirrored.Outlined.Chat, R.string.nav_chat),
        Destination(Routes.AGENT.replace("?projectId={projectId}", ""), Icons.Outlined.SmartToy, R.string.nav_agent),
        Destination(Routes.TERMINAL.replace("?projectId={projectId}", ""), Icons.Outlined.Terminal, R.string.nav_terminal),
    )
}
