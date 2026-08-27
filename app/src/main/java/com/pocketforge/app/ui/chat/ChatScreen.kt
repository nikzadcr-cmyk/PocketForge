package com.pocketforge.app.ui.chat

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.pocketforge.app.R
import com.pocketforge.app.core.designsystem.PfDimens
import com.pocketforge.app.core.designsystem.PfShapes
import com.pocketforge.app.domain.model.ChatMessage
import com.pocketforge.app.ui.components.MarkdownText
import com.pocketforge.app.ui.components.PfTopBar
import java.text.DateFormat

/** AI Chat (spec §18): streaming, markdown, history drawer, copy, stop, error states. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    projectId: Long?,
    initialConversationId: Long?,
    onBack: () -> Unit,
    onOpenPalette: () -> Unit,
    viewModel: ChatViewModel = hiltViewModel(),
) {
    val ui by viewModel.ui.collectAsState()
    var input by remember { mutableStateOf("") }
    var showHistory by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val clipboard = LocalClipboardManager.current

    LaunchedEffect(projectId, initialConversationId) {
        viewModel.start(projectId, initialConversationId)
        if (initialConversationId == null) viewModel.newConversation()
    }
    LaunchedEffect(ui.messages.size, ui.streamingText) {
        if (ui.messages.isNotEmpty() || ui.streamingText.isNotEmpty()) {
            listState.animateScrollToItem((ui.messages.size + if (ui.streamingText.isNotEmpty()) 1 else 0).coerceAtLeast(0))
        }
    }

    Column(Modifier.fillMaxSize()) {
        PfTopBar(
            title = ui.conversation?.title ?: stringResource(R.string.nav_chat),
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

        ui.contextSummary?.let {
            Text(
                it,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = PfDimens.lg),
            )
        }
        ui.providerName?.let {
            Text(
                it,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = PfDimens.lg),
            )
        }

        ui.error?.let { err ->
            Surface(
                color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
                shape = PfShapes.chip,
                modifier = Modifier.fillMaxWidth().padding(horizontal = PfDimens.lg, vertical = PfDimens.xs),
            ) {
                Row(
                    Modifier.padding(PfDimens.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        err,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { /* dismiss via state reset */ }, modifier = Modifier.size(20.dp)) {
                        Icon(Icons.Outlined.Close, contentDescription = null, modifier = Modifier.size(14.dp))
                    }
                }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(PfDimens.lg),
            verticalArrangement = Arrangement.spacedBy(PfDimens.md),
        ) {
            items(ui.messages, key = { it.id }) { message ->
                MessageBubble(message = message, onCopy = { clipboard.setText(AnnotatedString(message.content)) })
            }
            if (ui.streamingText.isNotEmpty()) {
                item {
                    StreamingBubble(text = ui.streamingText, onStop = { viewModel.stopStreaming() })
                }
            }
        }

        // Composer
        Row(
            Modifier
                .fillMaxWidth()
                .imePadding()
                .padding(PfDimens.md),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(PfDimens.sm),
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                placeholder = { Text(stringResource(R.string.chat_input_hint)) },
                modifier = Modifier.weight(1f),
                maxLines = 5,
                shape = PfShapes.input,
            )
            if (ui.busy) {
                IconButton(
                    onClick = { viewModel.stopStreaming() },
                    modifier = Modifier.size(52.dp).background(MaterialTheme.colorScheme.error.copy(alpha = 0.15f), PfShapes.input),
                ) {
                    Icon(Icons.Outlined.Stop, contentDescription = stringResource(R.string.action_stop), tint = MaterialTheme.colorScheme.error)
                }
            } else {
                IconButton(
                    onClick = {
                        viewModel.send(input)
                        input = ""
                    },
                    enabled = input.isNotBlank(),
                    modifier = Modifier.size(52.dp).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f), PfShapes.input),
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = stringResource(R.string.action_send), tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }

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
                                DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(java.util.Date(conv.updatedAt)),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { viewModel.deleteConversation(conv.id) }) {
                            Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.action_delete), modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
            Spacer(Modifier.padding(PfDimens.xl))
        }
    }
}

@Composable
private fun MessageBubble(message: ChatMessage, onCopy: () -> Unit) {
    val isUser = message.role == ChatMessage.Role.USER
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
    ) {
        Surface(
            color = if (isUser) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(
                topStart = 16.dp, topEnd = 16.dp,
                bottomStart = if (isUser) 16.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 16.dp,
            ),
            tonalElevation = if (isUser) 0.dp else 2.dp,
            modifier = Modifier.widthIn(max = 340.dp),
        ) {
            Column(Modifier.padding(PfDimens.md)) {
                MarkdownText(markdown = message.content)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        DateFormat.getTimeInstance(DateFormat.SHORT).format(java.util.Date(message.createdAt)),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = onCopy, modifier = Modifier.size(22.dp)) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = stringResource(R.string.action_copy), modifier = Modifier.size(13.dp))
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
            modifier = Modifier.widthIn(max = 340.dp),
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
