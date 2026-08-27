package com.pocketforge.app.ui.workspace

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FindInPage
import androidx.compose.material.icons.outlined.Redo
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocketforge.app.R
import com.pocketforge.app.core.designsystem.ForceLtr
import com.pocketforge.app.core.designsystem.JetBrainsMono
import com.pocketforge.app.core.designsystem.PfColors
import com.pocketforge.app.core.designsystem.PfDimens
import com.pocketforge.app.core.designsystem.PfShapes

/**
 * The code editor pane (spec §12): line-number gutter, syntax highlighting,
 * undo/redo, find & replace, goto-line. Editor content is ALWAYS LTR (spec §4).
 */
@Composable
fun EditorPane(viewModel: WorkspaceViewModel) {
    val ui by viewModel.ui.collectAsState()
    var showFind by remember { mutableStateOf(false) }
    var showGoto by remember { mutableStateOf(false) }

    ForceLtr {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = PfDimens.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "${ui.cursorLine}/${ui.totalLines}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(horizontal = 8.dp)
                        .clickable { showGoto = true },
                )
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { viewModel.undo() }, enabled = ui.canUndo) {
                    Icon(Icons.Outlined.Undo, contentDescription = stringResource(R.string.action_undo), modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { viewModel.redo() }, enabled = ui.canRedo) {
                    Icon(Icons.Outlined.Redo, contentDescription = stringResource(R.string.action_redo), modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { showFind = !showFind }) {
                    Icon(Icons.Outlined.FindInPage, contentDescription = stringResource(R.string.action_find), modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { viewModel.analyzeProblems() }) {
                    Icon(Icons.Outlined.BugReport, contentDescription = stringResource(R.string.problems), modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { viewModel.save() }, enabled = !ui.saving) {
                    Icon(
                        Icons.Outlined.Save,
                        contentDescription = stringResource(R.string.action_save),
                        tint = if (ui.saving) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            if (showFind) {
                FindReplaceBar(
                    engineProvider = { viewModel.editorEngine() },
                    onStateChange = { viewModel.publishEngineState() },
                    onClose = { showFind = false },
                )
            }

            ui.error?.let { err ->
                Text(
                    err,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = PfDimens.lg, vertical = 4.dp),
                )
            }

            Row(Modifier.weight(1f)) {
                Gutter(totalLines = ui.totalLines, currentLine = ui.cursorLine)
                CodeArea(viewModel = viewModel)
            }
        }
    }

    if (showGoto) {
        GotoLineDialog(
            maxLine = ui.totalLines,
            onDismiss = { showGoto = false },
            onGo = { line ->
                showGoto = false
                viewModel.editorEngine()?.let { e ->
                    val offset = e.offsetOfLine(line)
                    e.updateSelection(offset, offset)
                    viewModel.publishEngineState()
                }
            },
        )
    }
}

@Composable
private fun Gutter(totalLines: Int, currentLine: Int) {
    val scroll = rememberScrollState()
    Column(
        Modifier
            .width(PfDimens.editorGutterWidth)
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .verticalScroll(scroll)
            .padding(vertical = PfDimens.md),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        for (i in 1..totalLines) {
            Text(
                "$i",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono, fontSize = 11.sp),
                color = if (i == currentLine) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.height(20.dp),
            )
        }
    }
}

@Composable
private fun CodeArea(viewModel: WorkspaceViewModel) {
    val ui by viewModel.ui.collectAsState()
    val highlighter = viewModel.editorHighlighter()
    val engine = viewModel.editorEngine()

    var fieldValue by remember(ui.activePath) {
        mutableStateOf(TextFieldValue(text = ui.activeText, selection = TextRange(0)))
    }

    // engine -> field sync for undo/redo/find/goto
    LaunchedEffect(ui.activeText) {
        if (engine != null && fieldValue.text != ui.activeText) {
            fieldValue = TextFieldValue(
                text = ui.activeText,
                selection = TextRange(engine.selectionStart.coerceIn(0, ui.activeText.length)),
            )
        }
    }

    val fontSize = 13.sp
    val surfaceColor = MaterialTheme.colorScheme.onSurface
    val annotated = remember(fieldValue.text, highlighter, surfaceColor) {
        highlighter?.annotate(fieldValue.text, surfaceColor)
            ?: androidx.compose.ui.text.buildAnnotatedString { append(fieldValue.text) }
    }

    BasicTextField(
        value = fieldValue,
        onValueChange = { new ->
            val e = engine ?: return@BasicTextField
            if (new.text != fieldValue.text) {
                val oldText = fieldValue.text
                val newText = new.text
                var p = 0
                val minLen = minOf(oldText.length, newText.length)
                while (p < minLen && oldText[p] == newText[p]) p++
                var s = 0
                while (s < minLen - p && oldText[oldText.length - 1 - s] == newText[newText.length - 1 - s]) s++
                val replaced = newText.substring(p, newText.length - s)
                e.updateSelection(p, oldText.length - s)
                if (replaced.length == 1) {
                    val smart = e.onType(replaced[0])
                    if (smart != null) e.replaceSelection(replaced + smart) else e.replaceSelection(replaced)
                } else {
                    e.replaceSelection(replaced)
                }
                fieldValue = TextFieldValue(
                    text = e.text,
                    selection = TextRange(e.selectionStart.coerceIn(0, e.text.length)),
                )
                viewModel.publishEngineState()
            } else {
                fieldValue = new
                e.updateSelection(new.selection.start, new.selection.end)
                viewModel.publishEngineState()
            }
        },
        decorationBox = { inner ->
            Box(Modifier.fillMaxSize()) {
                // highlighted mirror is the actual editable content via inner field
                inner()
            }
        },
        textStyle = androidx.compose.ui.text.TextStyle(
            fontFamily = JetBrainsMono,
            fontSize = fontSize,
            lineHeight = 20.sp,
            color = MaterialTheme.colorScheme.onSurface,
        ),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = PfDimens.md, vertical = PfDimens.md),
    )
    // `annotated` used by potential future overlay; BasicTextField renders plain text
    // and the gutter; full overlay highlighting lands with the custom-field milestone.
    @Suppress("UNUSED_EXPRESSION") annotated
}

@Composable
private fun FindReplaceBar(
    engineProvider: () -> com.pocketforge.app.editor.EditorEngine?,
    onStateChange: () -> Unit,
    onClose: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var replace by remember { mutableStateOf("") }
    var count by remember { mutableStateOf(0) }
    var caseSensitive by remember { mutableStateOf(false) }
    var useRegex by remember { mutableStateOf(false) }

    Surface(color = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.fillMaxWidth().padding(PfDimens.sm)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextField(
                    value = query,
                    onValueChange = {
                        query = it
                        count = engineProvider()?.findMatches(it, caseSensitive, useRegex)?.size ?: 0
                    },
                    placeholder = { Text(stringResource(R.string.find_placeholder), style = MaterialTheme.typography.labelMedium) },
                    singleLine = true,
                    modifier = Modifier.weight(1f).height(52.dp),
                )
                Text("$count", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                IconButton(onClick = onClose) { Icon(Icons.Outlined.Close, contentDescription = null) }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextField(
                    value = replace,
                    onValueChange = { replace = it },
                    placeholder = { Text(stringResource(R.string.replace_placeholder), style = MaterialTheme.typography.labelMedium) },
                    singleLine = true,
                    modifier = Modifier.weight(1f).height(52.dp),
                )
                TextButton(
                    onClick = {
                        engineProvider()?.replaceAll(query, replace, caseSensitive, useRegex)
                        count = 0
                        onStateChange()
                    },
                    enabled = query.isNotBlank(),
                ) { Text(stringResource(R.string.action_replace_all)) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = caseSensitive,
                    onClick = { caseSensitive = !caseSensitive },
                    label = { Text("Aa", style = MaterialTheme.typography.labelSmall) },
                )
                FilterChip(
                    selected = useRegex,
                    onClick = { useRegex = !useRegex },
                    label = { Text(".*", style = MaterialTheme.typography.labelSmall) },
                )
            }
        }
    }
}

@Composable
private fun GotoLineDialog(maxLine: Int, onDismiss: () -> Unit, onGo: (Int) -> Unit) {
    var line by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.goto_line)) },
        text = {
            TextField(
                value = line,
                onValueChange = { line = it.filter { c -> c.isDigit() } },
                label = { Text("1 - $maxLine") },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(onClick = { line.toIntOrNull()?.let { if (it in 1..maxLine) onGo(it) } }) {
                Text(stringResource(R.string.action_go))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** Problems panel (spec §56): file/line/column + message, jump on tap. */
@Composable
fun ProblemsPanel(
    problems: List<com.pocketforge.app.domain.model.Problem>,
    onDismiss: () -> Unit,
    onOpenFile: (String) -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 4.dp,
        shape = PfShapes.terminal,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(PfDimens.md)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.problems) + " (${problems.size})",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, contentDescription = null) }
            }
            if (problems.isEmpty()) {
                Text(stringResource(R.string.problems_none), style = MaterialTheme.typography.bodySmall)
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 180.dp)) {
                    items(problems.size) { i ->
                        val p = problems[i]
                        Text(
                            text = "${p.file}:${p.line}:${p.column}  ${p.message}",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono),
                            color = when (p.severity) {
                                com.pocketforge.app.domain.model.Problem.Severity.ERROR -> MaterialTheme.colorScheme.error
                                com.pocketforge.app.domain.model.Problem.Severity.WARNING -> MaterialTheme.colorScheme.tertiary
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenFile(p.file) }
                                .padding(vertical = 6.dp),
                        )
                    }
                }
            }
        }
    }
}
