package com.pocketforge.app.ui.command

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pocketforge.app.R
import com.pocketforge.app.core.designsystem.PfDimens
import com.pocketforge.app.ui.components.SearchBarField
import com.pocketforge.app.ui.navigation.Routes

/** Command Palette (spec §52): quick navigation + actions, fuzzy-filtered. */
@Composable
fun CommandPaletteSheet(
    projectId: Long?,
    onClose: () -> Unit,
    onNavigate: (String) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val context = androidx.compose.ui.platform.LocalContext.current

    data class Cmd(val icon: ImageVector, val title: String, val run: () -> Unit)

    val commands = remember(projectId, context) {
        buildList {
            add(Cmd(Icons.Outlined.Home, context.getString(R.string.nav_home)) { onNavigate(Routes.HOME) })
            add(Cmd(Icons.Outlined.Code, context.getString(R.string.nav_projects)) { onNavigate(Routes.PROJECTS) })
            if (projectId != null) {
                add(Cmd(Icons.Outlined.Code, context.getString(R.string.open_workspace)) { onNavigate(Routes.workspace(projectId)) })
            }
            add(Cmd(Icons.AutoMirrored.Outlined.Chat, context.getString(R.string.nav_chat)) { onNavigate(Routes.chat(null, projectId)) })
            add(Cmd(Icons.Outlined.SmartToy, context.getString(R.string.nav_agent)) { onNavigate(Routes.agent(projectId)) })
            add(Cmd(Icons.Outlined.Terminal, context.getString(R.string.nav_terminal)) { onNavigate(Routes.terminal(projectId)) })
            add(Cmd(Icons.Outlined.Search, context.getString(R.string.nav_search)) { onNavigate(Routes.search(projectId)) })
            add(Cmd(Icons.Outlined.Save, context.getString(R.string.nav_git)) { onNavigate(Routes.git(projectId)) })
            add(Cmd(Icons.Outlined.Settings, context.getString(R.string.nav_settings)) { onNavigate(Routes.SETTINGS) })
        }
    }

    val filtered = if (query.isBlank()) commands
    else commands.filter { it.title.contains(query, ignoreCase = true) }

    LaunchedEffect(Unit) { Unit }

    Surface(shape = androidx.compose.foundation.shape.RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)) {
        Column(Modifier.padding(vertical = PfDimens.lg)) {
            SearchBarField(
                query = query,
                onQueryChange = { query = it },
                onSearch = { filtered.firstOrNull()?.run(); },
                hint = stringResource(R.string.palette_hint),
            )
            LazyColumn {
                items(filtered, key = { it.title }) { cmd ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                cmd.run()
                                onClose()
                            }
                            .padding(horizontal = PfDimens.xl, vertical = PfDimens.md),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(cmd.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.padding(6.dp))
                        Text(cmd.title, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            Spacer(Modifier.padding(PfDimens.xl))
        }
    }
}
