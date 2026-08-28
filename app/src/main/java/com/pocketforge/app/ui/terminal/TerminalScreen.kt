package com.pocketforge.app.ui.terminal

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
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
import com.pocketforge.app.domain.model.TerminalLine

/** A raw terminal line the friendly-error layer can rewrite (v1.2.0 spec §11). */
private data class FriendlyError(val missingCommand: String?, val rawLine: TerminalLine)

private fun asFriendlyError(line: TerminalLine): String? {
    if (line.stream != TerminalLine.Stream.STDERR) return null
    // toybox: "<path>/sh: apt: inaccessible or not found"  |  mksh: "sh: apt: not found"
    val m = Regex("sh:\\s*([^:\\s]+):\\s*(inaccessible or not found|not found)").find(line.text) ?: return null
    return m.groupValues[1]
}

/**
 * Terminal (spec §14, v1.2.0): real persistent shell, multiple tabs, LTR always,
 * command history (↑/↓), Ctrl+C / Ctrl+D, clear, copy/paste, text selection,
 * extra-keys row, friendly command-unavailable cards with raw output in Developer Mode.
 */
@Composable
fun TerminalScreen(
    projectId: Long?,
    onBack: () -> Unit,
    onAskAi: (String) -> Unit,
    viewModel: TerminalViewModel = hiltViewModel(),
) {
    val ui by viewModel.ui.collectAsState()
    val tabs by viewModel.tabs.collectAsState()
    val listState = rememberLazyListState()
    val clipboard = LocalClipboardManager.current
    var showLearnMore by remember { mutableStateOf(false) }
    var inputValue by remember { mutableStateOf(TextFieldValue("")) }
    // Sync VM-driven changes (history, extra keys, paste) without stealing the cursor while typing.
    LaunchedEffect(ui.input) {
        if (ui.input != inputValue.text) {
            inputValue = TextFieldValue(ui.input, TextRange(ui.input.length))
        }
    }

    LaunchedEffect(projectId) { viewModel.start(projectId) }
    LaunchedEffect(ui.lines.size) {
        if (ui.lines.isNotEmpty()) listState.scrollToItem(ui.lines.size - 1)
    }

    ForceLtr {
        Column(Modifier.fillMaxSize().background(PfColors.TerminalBackground)) {

            // ---------- Header: back, tabs, new, clear, kill ----------
            Row(
                Modifier.fillMaxWidth().padding(horizontal = PfDimens.sm, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack, modifier = Modifier.size(36.dp)) {
                    Icon(
                        Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                        tint = PfColors.TerminalWhite,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Row(
                    Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    tabs.forEach { tab ->
                        val selected = tab.id == ui.activeSession
                        Surface(
                            color = if (selected) PfColors.DarkSurfaceHigh else Color.Transparent,
                            shape = PfShapes.chip,
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (selected) PfColors.TerminalGray.copy(alpha = 0.5f) else Color.Transparent,
                            ),
                            modifier = Modifier.padding(end = 6.dp).clickable { viewModel.selectTab(tab.id) },
                        ) {
                            Row(
                                Modifier.padding(start = 10.dp, top = 5.dp, bottom = 5.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    tab.title,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono, fontSize = 11.sp),
                                    color = PfColors.TerminalWhite,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                androidx.compose.foundation.layout.Spacer(Modifier.size(5.dp))
                                androidx.compose.foundation.layout.Box(
                                    Modifier
                                        .size(6.dp)
                                        .background(
                                            if (tab.alive) PfColors.TerminalGreen else PfColors.TerminalGray,
                                            RoundedCornerShape(3.dp),
                                        )
                                )
                                IconButton(
                                    onClick = { viewModel.closeTab(tab.id) },
                                    modifier = Modifier.size(18.dp),
                                ) {
                                    Icon(
                                        Icons.Outlined.Close,
                                        contentDescription = stringResource(R.string.action_close_tab),
                                        modifier = Modifier.size(11.dp),
                                        tint = PfColors.TerminalGray,
                                    )
                                }
                            }
                        }
                    }
                    IconButton(onClick = { viewModel.createSession() }, modifier = Modifier.size(28.dp)) {
                        Icon(
                            Icons.Outlined.Add,
                            contentDescription = stringResource(R.string.action_new_session),
                            tint = PfColors.TerminalWhite,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                IconButton(onClick = { viewModel.clearActive() }, modifier = Modifier.size(30.dp)) {
                    Icon(
                        Icons.Outlined.Delete,
                        contentDescription = stringResource(R.string.term_clear),
                        tint = PfColors.TerminalGray,
                        modifier = Modifier.size(16.dp),
                    )
                }
                IconButton(onClick = { viewModel.killActive() }, modifier = Modifier.size(30.dp)) {
                    Icon(
                        Icons.Outlined.Pause,
                        contentDescription = stringResource(R.string.term_kill_session),
                        tint = PfColors.TerminalGray,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            // ---------- cwd strip (always LTR, tap to copy) ----------
            Surface(
                color = PfColors.DarkSurface.copy(alpha = 0.7f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = PfDimens.sm)
                    .clickable { clipboard.setText(AnnotatedString(ui.cwd)) },
                shape = PfShapes.chip,
            ) {
                Text(
                    ui.cwd,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono, fontSize = 10.sp),
                    color = PfColors.TerminalGray,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }

            // ---------- Output ----------
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).padding(horizontal = PfDimens.md),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                items(ui.lines, key = { it.at.toString() + it.text.hashCode() }) { line ->
                    val missingCmd = asFriendlyError(line)
                    if (missingCmd != null && !ui.developerMode) {
                        CommandUnavailableCard(
                            command = missingCmd,
                            onLearnMore = { showLearnMore = true },
                        )
                    } else {
                        TerminalLineView(
                            line = line,
                            onAskAi = onAskAi,
                            onCopy = { clipboard.setText(AnnotatedString(line.text)) },
                        )
                    }
                }
            }

            // ---------- Extra keys row ----------
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = PfDimens.sm, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ExtraKey("Tab") { viewModel.appendSnippet("\t") }
                ExtraKey("/") { viewModel.appendSnippet("/") }
                ExtraKey("-") { viewModel.appendSnippet("-") }
                ExtraKey("~") { viewModel.appendSnippet("~") }
                ExtraKey("|") { viewModel.appendSnippet("|") }
                ExtraKey(".") { viewModel.appendSnippet("./") }
                ExtraKey("↑") { viewModel.historyUp() }
                ExtraKey("↓") { viewModel.historyDown() }
                ExtraKey(
                    "Ctrl+C",
                    fg = PfColors.TerminalRed,
                ) { viewModel.interrupt() }
                ExtraKey(
                    "Ctrl+D",
                    fg = PfColors.TerminalYellow,
                ) { viewModel.sendEof() }
                IconButton(onClick = { viewModel.pasteFromClipboard() }, modifier = Modifier.size(30.dp)) {
                    Icon(
                        Icons.Outlined.ContentCopy,
                        contentDescription = stringResource(R.string.action_paste),
                        tint = PfColors.TerminalGray,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }

            // ---------- Input ----------
            Row(
                Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .padding(horizontal = PfDimens.md, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(PfDimens.xs),
            ) {
                Text(
                    "$",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono),
                    color = PfColors.TerminalGreen,
                )
                BasicTextField(
                    value = inputValue,
                    onValueChange = {
                        inputValue = it
                        viewModel.setInput(it.text)
                    },
                    textStyle = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = JetBrainsMono,
                        color = PfColors.TerminalWhite,
                        fontSize = 13.sp,
                    ),
                    cursorBrush = SolidColor(PfColors.TerminalGreen),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Ascii,
                        imeAction = ImeAction.Send,
                    ),
                    keyboardActions = KeyboardActions(onSend = {
                        viewModel.submit()
                        inputValue = TextFieldValue("")
                    }),
                    modifier = Modifier.weight(1f).padding(vertical = 8.dp),
                )
                IconButton(onClick = { viewModel.submit() }, modifier = Modifier.size(32.dp)) {
                    Icon(
                        Icons.AutoMirrored.Outlined.Send,
                        contentDescription = stringResource(R.string.action_send),
                        tint = PfColors.TerminalGreen,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }

    if (showLearnMore) {
        AlertDialog(
            onDismissRequest = { showLearnMore = false },
            icon = { Icon(Icons.Outlined.Info, contentDescription = null, tint = PfColors.TerminalBlue) },
            title = { Text(stringResource(R.string.term_env_title)) },
            text = {
                Text(
                    stringResource(R.string.term_env_body),
                    style = MaterialTheme.typography.bodySmall,
                )
            },
            confirmButton = {
                TextButton(onClick = { showLearnMore = false }) {
                    Text(stringResource(R.string.action_ok))
                }
            },
        )
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun TerminalLineView(line: TerminalLine, onAskAi: (String) -> Unit, onCopy: () -> Unit) {
    val color = when (line.stream) {
        TerminalLine.Stream.STDIN -> PfColors.TerminalBlue
        TerminalLine.Stream.STDERR -> PfColors.TerminalRed
        TerminalLine.Stream.SYSTEM -> PfColors.TerminalYellow
        else -> PfColors.TerminalWhite
    }
    var showActions by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().combinedClickable(onClick = {}, onLongClick = { showActions = true })
    ) {
        SelectionContainer {
            Text(
                line.text,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono, fontSize = 12.sp),
                color = color,
            )
        }
        if (showActions) {
            Row(Modifier.padding(start = 8.dp, top = 2.dp)) {
                Text(
                    stringResource(R.string.action_copy),
                    style = MaterialTheme.typography.labelSmall,
                    color = PfColors.TerminalBlue,
                    modifier = Modifier
                        .padding(end = 16.dp)
                        .clickable {
                            onCopy()
                            showActions = false
                        },
                )
                Text(
                    stringResource(R.string.action_ask_ai_fix),
                    style = MaterialTheme.typography.labelSmall,
                    color = PfColors.TerminalBlue,
                    modifier = Modifier
                        .clickable {
                            showActions = false
                            onAskAi(line.text)
                        },
                )
            }
        } else if (line.stream == TerminalLine.Stream.STDERR) {
            Text(
                stringResource(R.string.action_ask_ai_fix),
                style = MaterialTheme.typography.labelSmall,
                color = PfColors.TerminalBlue,
                modifier = Modifier
                    .padding(start = 8.dp, top = 2.dp)
                    .clickable {
                        showActions = true
                    },
            )
        }
    }
}

@Composable
private fun CommandUnavailableCard(command: String, onLearnMore: () -> Unit) {
    Surface(
        color = PfColors.Warning.copy(alpha = 0.10f),
        shape = PfShapes.cardSmall,
        border = androidx.compose.foundation.BorderStroke(1.dp, PfColors.Warning.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(
                stringResource(R.string.term_command_unavailable_title),
                style = MaterialTheme.typography.labelMedium,
                color = PfColors.Warning,
            )
            androidx.compose.foundation.layout.Spacer(Modifier.size(4.dp))
            Text(
                stringResource(R.string.term_command_unavailable_body, command),
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono, fontSize = 11.sp),
                color = PfColors.TerminalWhite,
            )
            androidx.compose.foundation.layout.Spacer(Modifier.size(6.dp))
            Text(
                stringResource(R.string.term_learn_more),
                style = MaterialTheme.typography.labelMedium,
                color = PfColors.TerminalBlue,
                modifier = Modifier.clickable(onClick = onLearnMore),
            )
        }
    }
}

@Composable
private fun ExtraKey(label: String, fg: Color = PfColors.TerminalWhite, onTap: () -> Unit) {
    Surface(
        color = PfColors.DarkSurfaceHigh,
        shape = RoundedCornerShape(8.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, PfColors.DarkBorder.copy(alpha = 0.6f)),
        modifier = Modifier.clickable(onClick = onTap),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono, fontSize = 11.sp),
            color = fg,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}
