package com.pocketforge.app.ui.terminal

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.pocketforge.app.R
import com.pocketforge.app.domain.model.TerminalLine
import com.pocketforge.app.core.designsystem.ForceLtr
import com.pocketforge.app.core.designsystem.JetBrainsMono
import com.pocketforge.app.core.designsystem.PfColors
import com.pocketforge.app.core.designsystem.PfDimens
import com.pocketforge.app.core.designsystem.PfShapes

/**
 * Terminal (spec §14): REAL persistent shell sessions, multiple tabs, LTR always,
 * history via arrow keys, ask-AI on any output line.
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

    LaunchedEffect(projectId) { viewModel.start(projectId) }
    LaunchedEffect(ui.lines.size) {
        if (ui.lines.isNotEmpty()) listState.animateScrollToItem(ui.lines.size - 1)
    }

    ForceLtr {
        Column(Modifier.fillMaxSize().background(PfColors.TerminalBackground)) {
            // Header: back, tabs, new session, kill
            Row(
                Modifier.fillMaxWidth().padding(horizontal = PfDimens.xs, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.cd_back), tint = PfColors.TerminalWhite)
                }
                Row(
                    Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    tabs.forEach { tab ->
                        val selected = tab.id == ui.activeSession
                        Surface(
                            color = if (selected) PfColors.DarkSurfaceHigh else PfColors.TerminalBackground,
                            shape = PfShapes.chip,
                            modifier = Modifier.padding(end = 6.dp).clickable { viewModel.selectTab(tab.id) },
                        ) {
                            Row(
                                Modifier.padding(start = 10.dp, top = 4.dp, bottom = 4.dp, end = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "${tab.id.takeLast(4)} ${if (tab.alive) "●" else "○"}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                    color = if (tab.alive) PfColors.TerminalGreen else PfColors.TerminalGray,
                                )
                                IconButton(onClick = { viewModel.closeTab(tab.id) }, modifier = Modifier.size(20.dp)) {
                                    Icon(Icons.Outlined.Close, contentDescription = null, modifier = Modifier.size(12.dp), tint = PfColors.TerminalGray)
                                }
                            }
                        }
                    }
                    IconButton(onClick = { viewModel.createSession() }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Outlined.Add, contentDescription = stringResource(R.string.action_new_session), tint = PfColors.TerminalWhite, modifier = Modifier.size(16.dp))
                    }
                }
            }

            // Output
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).padding(horizontal = PfDimens.md),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                items(ui.lines) { line ->
                    TerminalLineView(line = line, onAskAi = onAskAi)
                }
            }

            // Input
            Row(
                Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .padding(PfDimens.md),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(PfDimens.sm),
            ) {
                Text(
                    "$ ",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono),
                    color = PfColors.TerminalGreen,
                )
                BasicTextField(
                    value = ui.input,
                    onValueChange = viewModel::setInput,
                    textStyle = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = JetBrainsMono,
                        color = PfColors.TerminalWhite,
                    ),
                    cursorBrush = SolidColor(PfColors.TerminalGreen),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Ascii,
                        imeAction = androidx.compose.ui.text.input.ImeAction.Send,
                    ),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSend = { viewModel.submit() }),
                    modifier = Modifier.weight(1f).padding(vertical = 8.dp),
                )
                IconButton(onClick = { viewModel.historyUp() }, modifier = Modifier.size(30.dp)) {
                    Text("↑", color = PfColors.TerminalGray)
                }
                IconButton(onClick = { viewModel.historyDown() }, modifier = Modifier.size(30.dp)) {
                    Text("↓", color = PfColors.TerminalGray)
                }
                IconButton(onClick = { viewModel.submit() }, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = stringResource(R.string.action_send), tint = PfColors.TerminalGreen, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun TerminalLineView(line: TerminalLine, onAskAi: (String) -> Unit) {
    val color = when (line.stream) {
        TerminalLine.Stream.STDIN -> PfColors.TerminalBlue
        TerminalLine.Stream.STDERR -> PfColors.TerminalRed
        TerminalLine.Stream.SYSTEM -> PfColors.TerminalYellow
        else -> PfColors.TerminalWhite
    }
    var longPressed by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    Column {
        Text(
            line.text,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono, fontSize = 12.sp),
            color = color,
        )
        if (line.stream == TerminalLine.Stream.STDERR && !longPressed) {
            Text(
                stringResource(R.string.action_ask_ai_fix),
                style = MaterialTheme.typography.labelSmall,
                color = PfColors.TerminalBlue,
                modifier = Modifier
                    .padding(start = 8.dp, top = 2.dp)
                    .clickable {
                        longPressed = true
                        onAskAi(line.text)
                    },
            )
        }
    }
}

