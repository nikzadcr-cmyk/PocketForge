package com.pocketforge.app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.pocketforge.app.R
import com.pocketforge.app.core.designsystem.PfColors
import com.pocketforge.app.core.designsystem.PfDimens
import com.pocketforge.app.core.designsystem.PfShapes
import com.pocketforge.app.domain.model.Project
import com.pocketforge.app.ui.components.CrashReportCard
import com.pocketforge.app.ui.components.EmptyState
import com.pocketforge.app.ui.components.SectionHeader
import java.text.DateFormat
import java.util.Calendar

/** Home (spec §9): greeting, quick actions, pinned + recent projects, shortcuts. */
@Composable
fun HomeScreen(
    onOpenProject: (Long) -> Unit,
    onOpenProjects: () -> Unit,
    onOpenChat: (Long?) -> Unit,
    onOpenTerminal: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenAgent: () -> Unit,
    onOpenCommandPalette: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val recent by viewModel.recentProjects.collectAsState()
    val pinned by viewModel.pinnedProjects.collectAsState()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(PfDimens.lg),
        verticalArrangement = Arrangement.spacedBy(PfDimens.md),
    ) {
        item { CrashReportCard() }
        item { GreetingHeader(onOpenSettings = onOpenSettings, onOpenPalette = onOpenCommandPalette) }

        item {
            QuickActions(
                onNewProject = onOpenProjects,
                onOpenTerminal = onOpenTerminal,
                onAskAi = { onOpenChat(null) },
                onOpenAgent = onOpenAgent,
                onOpenSearch = onOpenSearch,
            )
        }

        if (pinned.isNotEmpty()) {
            item { SectionHeader(stringResource(R.string.home_pinned)) }
            items(pinned, key = { "p${it.id}" }) { project ->
                ProjectCard(project, onClick = { onOpenProject(project.id) })
            }
        }

        item { SectionHeader(stringResource(R.string.home_recent), action = {
            Text(
                stringResource(R.string.home_view_all),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clickable(onClick = onOpenProjects)
                    .padding(horizontal = 4.dp),
            )
        }) }

        if (recent.isEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth(), shape = PfShapes.card) {
                    EmptyState(
                        title = stringResource(R.string.home_empty_title),
                        body = stringResource(R.string.home_empty_body),
                        actionLabel = stringResource(R.string.action_new_project),
                        onAction = onOpenProjects,
                        modifier = Modifier.height(280.dp),
                    )
                }
            }
        } else {
            items(recent, key = { it.id }) { project ->
                ProjectCard(project, onClick = { onOpenProject(project.id) })
            }
        }

        item { Spacer(Modifier.height(PfDimens.xl)) }
    }
}

@Composable
private fun GreetingHeader(onOpenSettings: () -> Unit, onOpenPalette: () -> Unit) {
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    val greeting = stringResource(
        when {
            hour < 5 -> R.string.greeting_night
            hour < 12 -> R.string.greeting_morning
            hour < 17 -> R.string.greeting_afternoon
            else -> R.string.greeting_evening
        }
    )
    val accentSoft = MaterialTheme.colorScheme.primaryContainer
    // Hero card: subtle accent gradient behind the greeting.
    Box(
        Modifier
            .fillMaxWidth()
            .background(
                brush = androidx.compose.ui.graphics.Brush.linearGradient(
                    0f to accentSoft.copy(alpha = 0.55f),
                    1f to MaterialTheme.colorScheme.surface,
                ),
                shape = PfShapes.card,
            )
            .padding(PfDimens.lg)
    ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(greeting, style = MaterialTheme.typography.headlineMedium)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        stringResource(R.string.app_tagline),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onOpenPalette) {
                    Icon(Icons.Outlined.Search, contentDescription = stringResource(R.string.cd_command_palette))
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Outlined.Tune, contentDescription = stringResource(R.string.nav_settings))
                }
            }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun QuickActions(
    onNewProject: () -> Unit,
    onOpenTerminal: () -> Unit,
    onAskAi: () -> Unit,
    onOpenAgent: () -> Unit,
    onOpenSearch: () -> Unit,
) {
    data class Action(val icon: androidx.compose.ui.graphics.vector.ImageVector, val label: String, val run: () -> Unit)
    val actions = listOf(
        Action(Icons.Outlined.Add, stringResource(R.string.action_new_project), onNewProject),
        Action(Icons.Outlined.Terminal, stringResource(R.string.action_terminal), onOpenTerminal),
        Action(Icons.AutoMirrored.Outlined.Chat, stringResource(R.string.action_ask_ai), onAskAi),
        Action(Icons.Outlined.SmartToy, stringResource(R.string.action_agent), onOpenAgent),
        Action(Icons.Outlined.Search, stringResource(R.string.action_search), onOpenSearch),
    )
    // Pill buttons wrap naturally (FlowRow): no clipped Persian labels, tidy rows.
    androidx.compose.foundation.layout.FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(PfDimens.sm),
        verticalArrangement = Arrangement.spacedBy(PfDimens.sm),
    ) {
        for (a in actions) {
            Surface(
                shape = PfShapes.cardSmall,
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                ),
            ) {
                Row(
                    Modifier
                        .clickable(onClick = a.run)
                        .padding(horizontal = PfDimens.md, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(PfDimens.sm),
                ) {
                    Icon(
                        a.icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(a.label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
        }
    }
}

@Composable
fun ProjectCard(project: Project, onClick: () -> Unit, onPin: (() -> Unit)? = null) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = PfShapes.card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Row(
            Modifier.padding(PfDimens.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PfDimens.md),
        ) {
            Surface(
                shape = PfShapes.chip,
                color = PfColors.accentOf("purple").soft,
            ) {
                Text(
                    project.language.take(3).uppercase(),
                    Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Column(Modifier.weight(1f)) {
                Text(project.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                        .format(java.util.Date(project.updatedAt)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (onPin != null) {
                IconButton(onClick = onPin) {
                    Icon(
                        Icons.Outlined.PushPin,
                        contentDescription = stringResource(R.string.action_pin),
                        tint = if (project.isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                Icon(
                    Icons.Outlined.FolderOpen,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
