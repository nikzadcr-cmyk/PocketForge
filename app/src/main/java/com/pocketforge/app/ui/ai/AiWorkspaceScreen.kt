package com.pocketforge.app.ui.ai

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.pocketforge.app.R
import com.pocketforge.app.core.designsystem.ForceLtr
import com.pocketforge.app.core.designsystem.JetBrainsMono
import com.pocketforge.app.core.designsystem.PfColors
import com.pocketforge.app.core.designsystem.PfDimens
import com.pocketforge.app.core.designsystem.PfShapes
import com.pocketforge.app.domain.model.ChatMessage
import com.pocketforge.app.domain.model.MessageMode
import com.pocketforge.app.ui.components.MarkdownText
import com.pocketforge.app.ui.components.PfTopBar
import java.net.URI
import java.text.DateFormat

/**
 * Unified AI Workspace (spec §2): Chat / Agent / Plan are MODES of one conversation.
 * Same context, same project, same history — mode switching never creates a new chat.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun AiWorkspaceScreen(
    projectId: Long?,
    initialConversationId: Long?,
    initialMode: WorkspaceMode?,
    onBack: () -> Unit,
    viewModel: AiWorkspaceViewModel = hiltViewModel(),
) {
    val ui by viewModel.ui.collectAsState()
    var input by remember { mutableStateOf("") }
    var showHistory by remember { mutableStateOf(false) }
    var showModelSheet by remember { mutableStateOf(false) }
    var showAttachSheet by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val clipboard = LocalClipboardManager.current

    LaunchedEffect(projectId, initialConversationId, initialMode) {
        viewModel.start(projectId?.takeIf { it > 0 }, initialConversationId, initialMode)
        if (initialConversationId == null) viewModel.newConversation()
    }
    val totalItems = ui.messages.size + (if (ui.streamingText.isNotEmpty()) 1 else 0) +
            (if (ui.agentRunning != null) 1 else 0)
    LaunchedEffect(totalItems, ui.streamingText, ui.liveActivity.size) {
        if (totalItems > 0) listState.animateScrollToItem((totalItems - 1).coerceAtLeast(0))
    }

    Column(Modifier.fillMaxSize()) {
        PfTopBar(
            title = ui.conversation?.title ?: stringResource(R.string.ws_title),
            onBack = onBack,
            actions = {
                IconButton(onClick = { viewModel.newConversation() }) {
                    Icon(Icons.AutoMirrored.Outlined.Chat, contentDescription = stringResource(R.string.action_new_chat))
                }
                IconButton(onClick = { showHistory = true }) {
                    Icon(Icons.Outlined.History, contentDescription = stringResource(R.string.chat_history))
                }
            },
        )

        // context + provider status strip
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = PfDimens.lg, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PfDimens.sm),
        ) {
            ui.contextSummary?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
            Spacer(Modifier.weight(1f))
            ProviderStatusChip(
                name = ui.activeProvider?.let { "${it.name} · ${it.model}" },
                onClick = { showModelSheet = true },
            )
        }

        ui.error?.let { err ->
            ErrorBar(text = err, onDismiss = viewModel::dismissError)
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(PfDimens.lg),
            verticalArrangement = Arrangement.spacedBy(PfDimens.md),
        ) {
            items(ui.messages, key = { it.id }) { message ->
                MessageItem(
                    message = message,
                    isLastAssistant = message.id == ui.messages.lastOrNull {
                        it.role == ChatMessage.Role.ASSISTANT
                    }?.id,
                    canHandOff = ui.mode == WorkspaceMode.CHAT && ui.agentRunning == null,
                    onCopy = { clipboard.setText(AnnotatedString(message.content)) },
                    onRunInAgent = { viewModel.runInAgent(message.content) },
                )
            }

            ui.search.let { search ->
                if (search.busy) {
                    item {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(PfDimens.sm),
                        ) {
                            androidx.compose.material3.CircularProgressIndicator(
                                modifier = Modifier.size(13.dp), strokeWidth = 1.6.dp,
                            )
                            Text(
                                stringResource(R.string.ws_searching),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else if (search.hits.isNotEmpty()) {
                    item {
                        SourcesCard(hits = search.hits)
                    }
                }
            }

            if (ui.streamingText.isNotEmpty()) {
                item {
                    StreamingBubble(text = ui.streamingText, onStop = { viewModel.stopStreaming() })
                }
            }

            if (ui.agentRunning != null) {
                item(key = "agent-live") {
                    AgentActivityCard(
                        items = ui.liveActivity,
                        step = ui.agentRunning?.step,
                    )
                }
            }
        }

        // ---------- Composer ----------
        Composer(
            ui = ui,
            input = input,
            onInputChange = { input = it },
            onSend = {
                viewModel.send(input)
                input = ""
            },
            onStop = viewModel::stopStreaming,
            onModeChange = viewModel::setMode,
            onToggleWeb = viewModel::toggleWebSearch,
            onOpenModels = { showModelSheet = true },
            onOpenAttach = { showAttachSheet = true },
            onRemoveAttachment = viewModel::removeAttachment,
        )
    }

    // ---------- history sheet ----------
    if (showHistory) {
        ModalBottomSheet(onDismissRequest = { showHistory = false }) {
            Text(
                stringResource(R.string.chat_history),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = PfDimens.lg, vertical = PfDimens.sm),
            )
            LazyColumn(Modifier.height(420.dp).padding(horizontal = PfDimens.lg)) {
                items(ui.conversations, key = { it.id }) { conv ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                viewModel.selectConversation(conv.id)
                                showHistory = false
                            }
                            .padding(vertical = PfDimens.md),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(conv.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                                    .format(java.util.Date(conv.updatedAt)),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { viewModel.deleteConversation(conv.id) }) {
                            Icon(
                                Icons.Outlined.Close, contentDescription = stringResource(R.string.action_delete),
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.padding(PfDimens.xl))
        }
    }

    // ---------- model selector sheet ----------
    if (showModelSheet) {
        ModelSelectorSheet(
            ui = ui,
            onSelectProvider = viewModel::setActiveProvider,
            onFetchModels = viewModel::fetchModels,
            onSelectModel = {
                viewModel.setModel(it)
                showModelSheet = false
            },
            onDismiss = { showModelSheet = false },
        )
    }

    // ---------- attachment picker ----------
    if (showAttachSheet) {
        AttachmentPickerSheet(
            viewModel = viewModel,
            onPick = {
                viewModel.addAttachment(it)
                showAttachSheet = false
            },
            onDismiss = { showAttachSheet = false },
        )
    }

    ui.pendingPermission?.let { req ->
        AgentPermissionDialog(
            request = req,
            onAllow = viewModel::approveAgent,
            onDeny = viewModel::denyAgent,
        )
    }
}

@Composable
private fun ProviderStatusChip(name: String?, onClick: () -> Unit) {
    val configured = name != null
    Surface(
        color = if (configured) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
        else MaterialTheme.colorScheme.surfaceVariant,
        shape = PfShapes.chip,
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                Modifier
                    .size(6.dp)
                    .background(
                        if (configured) PfColors.Success else PfColors.Warning,
                        RoundedCornerShape(3.dp),
                    )
            )
            Text(
                name ?: stringResource(R.string.ws_not_configured),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ErrorBar(text: String, onDismiss: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
        shape = PfShapes.chip,
        modifier = Modifier.fillMaxWidth().padding(horizontal = PfDimens.lg, vertical = PfDimens.xs),
    ) {
        Row(Modifier.padding(PfDimens.sm), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onDismiss, modifier = Modifier.size(20.dp)) {
                Icon(Icons.Outlined.Close, contentDescription = null, modifier = Modifier.size(14.dp))
            }
        }
    }
}

/** Per-message text direction (spec §16): Persian content → RTL, English/code → LTR. */
private fun isRtlContent(text: String): Boolean =
    text.firstOrNull { it.code in 0x0600..0x06FF || it.code in 0xFB50..0xFEFF } != null

@Composable
private fun MessageItem(
    message: ChatMessage,
    isLastAssistant: Boolean,
    canHandOff: Boolean,
    onCopy: () -> Unit,
    onRunInAgent: () -> Unit,
) {
    val isUser = message.role == ChatMessage.Role.USER
    val rtl = isRtlContent(message.content)
    val isPlan = MessageMode.normalized(message.mode) == MessageMode.PLAN && !isUser
    val isAgentMsg = MessageMode.normalized(message.mode) == MessageMode.AGENT && !isUser

    Column(Modifier.fillMaxWidth()) {
        if (isPlan || isAgentMsg) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(bottom = 2.dp),
            ) {
                Text(
                    if (isPlan) stringResource(R.string.ws_badge_plan) else stringResource(R.string.ws_badge_agent),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isPlan) PfColors.Info else MaterialTheme.colorScheme.primary,
                )
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
        ) {
            val bubbleShape = if (isUser) {
                RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp)
            } else {
                RoundedCornerShape(16.dp, 16.dp, 16.dp, 4.dp)
            }
            Surface(
                color = if (isUser) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                else MaterialTheme.colorScheme.surface,
                shape = bubbleShape,
                tonalElevation = if (isUser) 0.dp else 2.dp,
                border = if (isUser) null else androidx.compose.foundation.BorderStroke(
                    1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.18f),
                ),
                modifier = Modifier.widthIn(max = 360.dp),
            ) {
                Column(Modifier.padding(PfDimens.md)) {
                    if (rtl) {
                        androidx.compose.runtime.CompositionLocalProvider(
                            androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Rtl
                        ) {
                            MarkdownText(markdown = message.content)
                        }
                    } else {
                        MarkdownText(markdown = message.content)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            DateFormat.getTimeInstance(DateFormat.SHORT).format(java.util.Date(message.createdAt)),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        message.model?.let {
                            Spacer(Modifier.size(6.dp))
                            Text(
                                it,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono, fontSize = 9.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = onCopy, modifier = Modifier.size(22.dp)) {
                            Icon(
                                Icons.Outlined.ContentCopy,
                                contentDescription = stringResource(R.string.action_copy),
                                modifier = Modifier.size(13.dp),
                            )
                        }
                    }
                }
            }
        }

        // sources (web search)
        if (message.sources.isNotEmpty()) {
            SourceChips(urls = message.sources)
        }

        // hand-off actions
        if (isPlan) {
            Row(Modifier.padding(top = 6.dp)) {
                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    shape = PfShapes.chip,
                    modifier = Modifier.clickable(onClick = onRunInAgent),
                ) {
                    Row(
                        Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            Icons.Outlined.PlayArrow,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            stringResource(R.string.ws_start_plan),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        } else if (isLastAssistant && !isUser && canHandOff &&
            MessageMode.normalized(message.mode) == MessageMode.CHAT
        ) {
            Row(Modifier.padding(top = 6.dp)) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = PfShapes.chip,
                    modifier = Modifier.clickable(onClick = onRunInAgent),
                ) {
                    Text(
                        stringResource(R.string.ws_handoff_agent),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
            }
        }
    }
}

// (icon references resolved via direct Icons.Outlined imports)

@Composable
private fun SourceChips(urls: List<String>) {
    var expanded by remember { mutableStateOf(false) }
    Column(Modifier.padding(top = 4.dp)) {
        Text(
            stringResource(R.string.ws_sources, urls.size),
            style = MaterialTheme.typography.labelSmall,
            color = PfColors.Info,
            modifier = Modifier.clickable { expanded = !expanded },
        )
        AnimatedVisibility(visible = expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                urls.take(5).forEach { url ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        shape = PfShapes.chip,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        ForceLtr {
                            Text(
                                url,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono, fontSize = 10.sp),
                                color = PfColors.Info,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SourcesCard(hits: List<com.pocketforge.app.domain.model.WebSearchHit>) {
    var expanded by remember { mutableStateOf(false) }
    Surface(
        color = PfColors.Info.copy(alpha = 0.08f),
        shape = PfShapes.cardSmall,
        border = androidx.compose.foundation.BorderStroke(1.dp, PfColors.Info.copy(alpha = 0.3f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(PfDimens.md)) {
            Text(
                stringResource(R.string.ws_sources_found, hits.size),
                style = MaterialTheme.typography.labelMedium,
                color = PfColors.Info,
                modifier = Modifier.clickable { expanded = !expanded },
            )
            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                    hits.take(5).forEach { hit ->
                        Column {
                            Text(
                                hit.title,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            ForceLtr {
                                Text(
                                    runCatching { URI(hit.url).host }.getOrDefault(hit.url),
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono, fontSize = 10.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StreamingBubble(text: String, onStop: () -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Start,
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(16.dp, 16.dp, 16.dp, 4.dp),
            tonalElevation = 2.dp,
            border = androidx.compose.foundation.BorderStroke(
                1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.18f),
            ),
            modifier = Modifier.widthIn(max = 360.dp),
        ) {
            Column(Modifier.padding(PfDimens.md)) {
                MarkdownText(markdown = text)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.CircularProgressIndicator(
                        modifier = Modifier.size(12.dp), strokeWidth = 1.5.dp,
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onStop) {
                        Text(stringResource(R.string.action_stop), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun Composer(
    ui: AiWorkspaceUi,
    input: String,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onModeChange: (WorkspaceMode) -> Unit,
    onToggleWeb: () -> Unit,
    onOpenModels: () -> Unit,
    onOpenAttach: () -> Unit,
    onRemoveAttachment: (String) -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp,
        modifier = Modifier.fillMaxWidth().imePadding(),
    ) {
        Column(Modifier.padding(horizontal = PfDimens.md, vertical = PfDimens.sm)) {
            // attachments
            if (ui.attachments.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(bottom = 6.dp),
                ) {
                    items(ui.attachments) { att ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = PfShapes.chip,
                        ) {
                            Row(
                                Modifier.padding(start = 10.dp, top = 4.dp, bottom = 4.dp, end = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ForceLtr {
                                    Text(
                                        att,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono, fontSize = 10.sp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                }
                                IconButton(onClick = { onRemoveAttachment(att) }, modifier = Modifier.size(18.dp)) {
                                    Icon(
                                        Icons.Outlined.Close,
                                        contentDescription = stringResource(R.string.action_delete),
                                        modifier = Modifier.size(11.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            OutlinedTextField(
                value = input,
                onValueChange = onInputChange,
                placeholder = {
                    Text(
                        stringResource(
                            when (ui.mode) {
                                WorkspaceMode.AGENT -> R.string.ws_input_hint_agent
                                WorkspaceMode.PLAN -> R.string.ws_input_hint_plan
                                else -> R.string.ws_input_hint_chat
                            }
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                },
                modifier = Modifier.fillMaxWidth(),
                maxLines = 5,
                minLines = 1,
                shape = PfShapes.input,
            )

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                IconButton(onClick = onOpenAttach, modifier = Modifier.size(30.dp)) {
                    Icon(
                        Icons.Outlined.AttachFile,
                        contentDescription = stringResource(R.string.ws_attach),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                // Mode selector — one workspace, three modes
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    ModeChip(stringResource(R.string.ws_mode_chat), ui.mode == WorkspaceMode.CHAT, accent) {
                        onModeChange(WorkspaceMode.CHAT)
                    }
                    ModeChip(stringResource(R.string.ws_mode_agent), ui.mode == WorkspaceMode.AGENT, accent) {
                        onModeChange(WorkspaceMode.AGENT)
                    }
                    ModeChip(stringResource(R.string.ws_mode_plan), ui.mode == WorkspaceMode.PLAN, accent) {
                        onModeChange(WorkspaceMode.PLAN)
                    }
                }
                Spacer(Modifier.weight(1f))
                // Web search toggle
                Surface(
                    color = if (ui.webSearch) PfColors.Info.copy(alpha = 0.15f) else Color.Transparent,
                    shape = PfShapes.chip,
                    modifier = Modifier.clickable(onClick = onToggleWeb),
                ) {
                    Row(
                        Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            Icons.Outlined.Language,
                            contentDescription = stringResource(R.string.ws_web_search),
                            tint = if (ui.webSearch) PfColors.Info else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
                if (ui.busy) {
                    IconButton(onClick = onStop, modifier = Modifier.size(36.dp)) {
                        Icon(
                            Icons.Outlined.Stop,
                            contentDescription = stringResource(R.string.action_stop),
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                } else {
                    IconButton(onClick = onSend, enabled = input.isNotBlank(), modifier = Modifier.size(36.dp)) {
                        Icon(
                            Icons.AutoMirrored.Outlined.Send,
                            contentDescription = stringResource(R.string.action_send),
                            tint = if (input.isNotBlank()) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
