package com.pocketforge.app.ui.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.pocketforge.app.R
import com.pocketforge.app.ui.agent.AgentScreen
import com.pocketforge.app.ui.chat.ChatScreen
import com.pocketforge.app.ui.command.CommandPaletteSheet
import com.pocketforge.app.ui.git.GitScreen
import com.pocketforge.app.ui.home.HomeScreen
import com.pocketforge.app.ui.projects.ProjectsScreen
import com.pocketforge.app.ui.search.SearchScreen
import com.pocketforge.app.ui.settings.SettingsScreen
import com.pocketforge.app.ui.terminal.TerminalScreen
import com.pocketforge.app.ui.workspace.WorkspaceScreen

/** App scaffold: bottom navigation + NavHost (mobile-first, spec §8). */
@Composable
fun PfApp(
    languageTag: String,
    onLanguageChanged: (String) -> Unit,
) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route.orEmpty()

    // Workspace-level screens hide the bottom bar for maximum editor/terminal space.
    val hideBar = currentRoute.startsWith("workspace/") || currentRoute.startsWith("command_palette")

    Scaffold(
        bottomBar = {
            if (!hideBar) {
                PfBottomBar(navController, currentRoute)
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = Routes.HOME,
            modifier = if (hideBar) Modifier else Modifier.padding(padding),
        ) {
            composable(Routes.HOME) {
                HomeScreen(
                    onOpenProject = { navController.navigate(Routes.workspace(it)) },
                    onOpenProjects = { navController.navigate(Routes.PROJECTS) },
                    onOpenChat = { navController.navigate(Routes.chat(null, it)) },
                    onOpenTerminal = { navController.navigate(Routes.terminal(null)) },
                    onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                    onOpenSearch = { navController.navigate(Routes.search(null)) },
                    onOpenAgent = { navController.navigate(Routes.agent(null)) },
                    onOpenCommandPalette = { navController.navigate(Routes.palette(null)) },
                )
            }
            composable(Routes.PROJECTS) {
                ProjectsScreen(
                    onOpenProject = { navController.navigate(Routes.workspace(it)) },
                    onOpenGit = { navController.navigate(Routes.git(null)) },
                )
            }
            composable(
                Routes.WORKSPACE,
                arguments = listOf(navArgument("projectId") { type = NavType.LongType }),
            ) { entry ->
                val projectId = entry.arguments?.getLong("projectId") ?: -1L
                WorkspaceScreen(
                    projectId = projectId,
                    onBack = { navController.popBackStack() },
                    onOpenChat = { navController.navigate(Routes.chat(null, projectId)) },
                    onOpenAgent = { navController.navigate(Routes.agent(projectId)) },
                    onOpenTerminal = { navController.navigate(Routes.terminal(projectId)) },
                    onOpenGit = { navController.navigate(Routes.git(projectId)) },
                    onOpenSearch = { navController.navigate(Routes.search(projectId)) },
                    onOpenPalette = { navController.navigate(Routes.palette(projectId)) },
                    onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                )
            }
            composable(
                Routes.CHAT,
                arguments = listOf(
                    navArgument("conversationId") { type = NavType.LongType; defaultValue = -1L },
                    navArgument("projectId") { type = NavType.LongType; defaultValue = -1L },
                ),
            ) { entry ->
                val convId = entry.arguments?.getLong("conversationId") ?: -1L
                val projectId = entry.arguments?.getLong("projectId") ?: -1L
                ChatScreen(
                    projectId = projectId.takeIf { it > 0 },
                    initialConversationId = convId.takeIf { it > 0 },
                    onBack = { navController.popBackStack() },
                    onOpenPalette = { navController.navigate(Routes.palette(projectId.takeIf { it > 0 })) },
                )
            }
            composable(
                Routes.AGENT,
                arguments = listOf(navArgument("projectId") { type = NavType.LongType; defaultValue = -1L }),
            ) { entry ->
                val projectId = entry.arguments?.getLong("projectId") ?: -1L
                AgentScreen(
                    projectId = projectId.takeIf { it > 0 },
                    onBack = { navController.popBackStack() },
                    onOpenTerminal = { navController.navigate(Routes.terminal(projectId.takeIf { it > 0 })) },
                )
            }
            composable(
                Routes.TERMINAL,
                arguments = listOf(navArgument("projectId") { type = NavType.LongType; defaultValue = -1L }),
            ) { entry ->
                val projectId = entry.arguments?.getLong("projectId") ?: -1L
                TerminalScreen(
                    projectId = projectId.takeIf { it > 0 },
                    onBack = { navController.popBackStack() },
                    onAskAi = { text -> navController.navigate(Routes.chat(null, projectId.takeIf { it > 0 })) },
                )
            }
            composable(
                Routes.SEARCH,
                arguments = listOf(navArgument("projectId") { type = NavType.LongType; defaultValue = -1L }),
            ) { entry ->
                val projectId = entry.arguments?.getLong("projectId") ?: -1L
                SearchScreen(
                    projectId = projectId.takeIf { it > 0 },
                    onBack = { navController.popBackStack() },
                    onOpenFile = { path ->
                        projectId.takeIf { it > 0 }?.let { pid ->
                            navController.navigate(Routes.workspace(pid))
                        }
                    },
                )
            }
            composable(
                Routes.GIT,
                arguments = listOf(navArgument("projectId") { type = NavType.LongType; defaultValue = -1L }),
            ) { entry ->
                val projectId = entry.arguments?.getLong("projectId") ?: -1L
                GitScreen(
                    projectId = projectId.takeIf { it > 0 },
                    onBack = { navController.popBackStack() },
                )
            }
            composable(Routes.SETTINGS) {
                SettingsScreen(
                    onBack = { navController.popBackStack() },
                    onLanguageChanged = onLanguageChanged,
                )
            }
            composable(
                Routes.COMMAND_PALETTE,
                arguments = listOf(navArgument("projectId") { type = NavType.LongType; defaultValue = -1L }),
            ) { entry ->
                val projectId = entry.arguments?.getLong("projectId") ?: -1L
                CommandPaletteSheet(
                    projectId = projectId.takeIf { it > 0 },
                    onClose = { navController.popBackStack() },
                    onNavigate = { route -> navController.navigate(route) },
                )
            }
        }
    }
}

@Composable
private fun PfBottomBar(navController: NavHostController, currentRoute: String) {
    NavigationBar {
        for (dest in BottomDestinations.items) {
            val selected = currentRoute.startsWith(dest.route.substringBefore('?'))
            NavigationBarItem(
                selected = selected,
                onClick = {
                    navController.navigate(dest.route) {
                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
                icon = { Icon(dest.icon, contentDescription = null) },
                label = { Text(stringResource(dest.labelRes), maxLines = 1) },
            )
        }
    }
}
