package com.infinitespecs.xr.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.xr.compose.spatial.ContentEdge
import androidx.xr.compose.spatial.Orbiter
import androidx.xr.compose.spatial.OrbiterOffsetType
import com.infinitespecs.xr.GlancePresentation
import com.infinitespecs.xr.HudNotice
import com.infinitespecs.xr.MarkdownLite
import com.infinitespecs.xr.TerminalInteractionLogic
import com.infinitespecs.xr.TerminalUiStateHolder
import com.infinitespecs.xr.TranscriptEntry
import com.infinitespecs.xr.bridge.McpSpecificationBridge

// ── Colour Palette (Amber Waveguide HUD Theme) ──────────────────────────────

private object HudColors {
    val Background = Color(0xDC0A0D14) // 85% opacity near-black for readability
    val Border = Color(0x33FFB300) // 20% opacity amber border
    val BorderActive = Color(0xFFFFB300) // Solid glowing amber border

    // Content text is always full-opacity amber: a see-through display cannot
    // be relied on to show the dark backdrop that faint text would need.
    val TextPrimary = Color(0xFFFFB300) // Waveguide glowing amber

    // Decoration only (placeholders, the log gutter) — never for content.
    val TextMuted = Color(0x66FFB300) // 40% opacity amber

    val CardBackground = Color(0x1AFFB300) // 10% opacity amber card background
    val FieldBackground = Color(0x80000000) // 50% black behind editable text

    val Alert = Color(0xFFFF5252) // Errors and destructive/stop actions
    val AlertBackground = Color(0x33FF5252)

    val DiffAdded = Color(0xFF4CAF50)
    val DiffRemoved = Color(0xFFF44336)
    val DiffHunk = Color(0xFF00BCD4)
}

// ── Type scale and target sizes ─────────────────────────────────────────────

private object HudType {
    val Title = 22.sp
    val Body = 17.sp

    /** The smallest size used for anything the user has to read. */
    val Label = 15.sp
}

private object HudDimens {
    /** Minimum height of anything clickable (Android's minimum touch target). */
    val MinTarget = 48.dp
    val MinTargetWidth = 72.dp
}

// ── Composable HUD UI Elements ──────────────────────────────────────────────

/**
 * Waveguide-style Terminal HUD panel displaying agent connection, session selection,
 * active logs and confirmation cards.
 *
 * With [viewMode] `HUD` and a live session, it renders the glance HUD instead
 * of the full terminal: one status line, and a card only when the agent needs
 * the user.
 */
@Composable
fun InfiniteSpecsTerminalHudPanel(
    modifier: Modifier = Modifier,
    agentState: String = "OFFLINE",
    prompt: String = "",
    detail: String = "",
    options: List<String> = emptyList(),
    transcript: List<TranscriptEntry> = emptyList(),
    connectionState: String = "DISCONNECTED",
    sessions: List<McpSpecificationBridge.SessionInfo> = emptyList(),
    sessionsFetched: Boolean = false,
    activeSessionId: String? = null,
    isListening: Boolean = false,
    viewMode: String = TerminalUiStateHolder.VIEW_MODE_SPACE,
    promptInput: String = "",
    activity: String = "",
    notice: HudNotice? = null,
    pendingSendSeconds: Int? = null,
    onPromptInputChange: (String) -> Unit = {},
    onViewModeToggle: () -> Unit = {},
    onStartDictation: () -> Unit = {},
    onStopDictation: () -> Unit = {},
    onConnect: (String, String) -> Unit = { _, _ -> },
    onSelectSession: (String) -> Unit = {},
    onDisconnect: () -> Unit = {},
    onInterrupt: () -> Unit = {},
    onSubmitPrompt: (String) -> Unit = {},
    onCancelPendingSend: () -> Unit = {},
    onOptionSelected: (String) -> Unit = {},
    onTrigger: () -> Unit = {},
) {
    var showSessionSelector by remember { mutableStateOf(false) }

    // Automatically transition views based on connection state and session info
    LaunchedEffect(sessionsFetched) {
        if (sessionsFetched) {
            showSessionSelector = true
        }
    }

    LaunchedEffect(connectionState) {
        if (connectionState == "DISCONNECTED") {
            showSessionSelector = false
        }
    }

    val sessionActive = connectionState == "CONNECTED" && activeSessionId != null

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(HudColors.Background)
            .border(1.dp, HudColors.Border, RoundedCornerShape(12.dp))
            .padding(16.dp),
    ) {
        when {
            // 1a. Glance HUD
            sessionActive && viewMode == TerminalUiStateHolder.VIEW_MODE_HUD -> {
                GlanceHudView(
                    content = GlancePresentation.content(
                        agentState = agentState,
                        prompt = prompt,
                        detail = detail,
                        options = options,
                        activity = activity,
                        isListening = isListening,
                        notice = notice,
                        pendingSendSeconds = pendingSendSeconds,
                        promptInput = promptInput,
                    ),
                    agentState = agentState,
                    detail = detail,
                    isListening = isListening,
                    onStartDictation = onStartDictation,
                    onStopDictation = onStopDictation,
                    onInterrupt = onInterrupt,
                    onCancelPendingSend = onCancelPendingSend,
                    onOptionSelected = onOptionSelected,
                )
            }

            // 1b. Active Terminal View
            sessionActive -> {
                ActiveTerminalView(
                    agentState = agentState,
                    prompt = prompt,
                    detail = detail,
                    options = options,
                    transcript = transcript,
                    sessionTitle = sessions.firstOrNull { it.id == activeSessionId }?.title.orEmpty(),
                    isListening = isListening,
                    promptInput = promptInput,
                    pendingSendSeconds = pendingSendSeconds,
                    onPromptInputChange = onPromptInputChange,
                    onStartDictation = onStartDictation,
                    onStopDictation = onStopDictation,
                    onInterrupt = onInterrupt,
                    onSubmitPrompt = onSubmitPrompt,
                    onCancelPendingSend = onCancelPendingSend,
                    onOptionSelected = onOptionSelected,
                )
            }

            // 2. Session Selector View
            showSessionSelector -> {
                SessionSelectorView(
                    sessions = sessions,
                    connectionState = connectionState,
                    onSelectSession = onSelectSession,
                    onBack = {
                        onDisconnect()
                        showSessionSelector = false
                    },
                )
            }

            // 3. Pairing / Configuration Entry View
            else -> {
                PairingConfigView(
                    connectionState = connectionState,
                    onConnect = onConnect,
                )
            }
        }

        // Secondary controls live on an orbiter so the panel itself only
        // carries what the current task needs.
        if (sessionActive) {
            SessionOrbiter(
                viewMode = viewMode,
                onViewModeToggle = onViewModeToggle,
                onDisconnect = onDisconnect,
            )
        }
    }
}

// ── Sub-Views ──────────────────────────────────────────────────────────────

@Composable
private fun SessionOrbiter(
    viewMode: String,
    onViewModeToggle: () -> Unit,
    onDisconnect: () -> Unit,
) {
    Orbiter(
        position = ContentEdge.Top,
        // Fully outside the panel, so it never covers the panel's own content.
        offset = 12.dp,
        offsetType = OrbiterOffsetType.InnerEdge,
        alignment = Alignment.End,
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(HudColors.Background)
                .border(1.dp, HudColors.Border, RoundedCornerShape(12.dp))
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HudButton(
                label = if (viewMode == TerminalUiStateHolder.VIEW_MODE_HUD) "FULL VIEW" else "GLANCE",
                onClick = onViewModeToggle,
            )
            HudButton(label = "LEAVE", onClick = onDisconnect)
        }
    }
}

@Composable
private fun PairingConfigView(
    connectionState: String,
    onConnect: (String, String) -> Unit,
) {
    var host by remember { mutableStateOf("10.0.2.2:3456") }
    var token by remember { mutableStateOf("") }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        HudText(text = "PAIR WITH WORKSTATION", size = HudType.Title, bold = true)

        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
        ) {
            HudTextField(
                value = host,
                onValueChange = { host = it },
                label = "Workstation IP / Host",
            )
            HudTextField(
                value = token,
                onValueChange = { token = it },
                label = "Bearer Token",
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HudText(
                text = when (connectionState) {
                    "CONNECTING" -> "CONNECTING..."
                    "ERROR" -> "AUTH ERROR / DISCONNECTED"
                    else -> "AWAITING PAIRING"
                },
                size = HudType.Label,
                color = if (connectionState == "ERROR") HudColors.Alert else HudColors.TextPrimary,
            )

            HudButton(
                label = "FETCH SESSIONS",
                onClick = { onConnect(host, token) },
                emphasized = true,
            )
        }
    }
}

@Composable
private fun SessionSelectorView(
    sessions: List<McpSpecificationBridge.SessionInfo>,
    connectionState: String,
    onSelectSession: (String) -> Unit,
    onBack: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HudText(
                text = if (connectionState == "CONNECTING") "CONNECTING..." else "SELECT SESSION (${sessions.size})",
                size = HudType.Title,
                bold = true,
                modifier = Modifier.weight(1f),
            )
            HudButton(label = "BACK", onClick = onBack)
        }

        Spacer(modifier = Modifier.height(10.dp))

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(sessions) { session ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = HudDimens.MinTarget)
                        .clip(RoundedCornerShape(6.dp))
                        .background(HudColors.CardBackground)
                        .border(1.dp, HudColors.Border, RoundedCornerShape(6.dp))
                        .clickable(role = Role.Button) { onSelectSession(session.id) }
                        .padding(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        HudText(
                            text = session.title.ifEmpty { "Untitled Session" },
                            size = HudType.Body,
                            bold = true,
                            maxLines = 1,
                            modifier = Modifier.weight(1f),
                        )
                        HudText(text = (session.status ?: "idle").uppercase(), size = HudType.Label)
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    // The folder name is what tells sessions apart; show the tail of the path.
                    HudText(
                        text = session.cwd.trimEnd('/').substringAfterLast('/').ifEmpty { session.cwd },
                        size = HudType.Label,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun ActiveTerminalView(
    agentState: String,
    prompt: String,
    detail: String,
    options: List<String>,
    transcript: List<TranscriptEntry>,
    sessionTitle: String,
    isListening: Boolean,
    promptInput: String,
    pendingSendSeconds: Int?,
    onPromptInputChange: (String) -> Unit,
    onStartDictation: () -> Unit,
    onStopDictation: () -> Unit,
    onInterrupt: () -> Unit,
    onSubmitPrompt: (String) -> Unit,
    onCancelPendingSend: () -> Unit,
    onOptionSelected: (String) -> Unit,
) {
    val submit = {
        if (promptInput.isNotEmpty()) {
            onSubmitPrompt(promptInput)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // 1. Header: which session, and what the agent is doing
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HudText(
                text = sessionTitle.ifEmpty { "SESSION" },
                size = HudType.Title,
                bold = true,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            HudText(text = agentState.replace('_', ' '), size = HudType.Label, bold = true)
        }

        Spacer(modifier = Modifier.height(8.dp))

        // 2. Console Workspace Layout
        Box(
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            if (agentState == "AWAITING_INPUT" && options.isNotEmpty()) {
                InteractiveInputCard(
                    prompt = prompt,
                    detail = detail,
                    options = options,
                    onOptionSelected = onOptionSelected,
                )
            } else {
                TranscriptView(transcript = transcript, agentState = agentState)
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // 3. User prompt text input box
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = HudDimens.MinTarget)
                    .background(HudColors.FieldBackground, RoundedCornerShape(6.dp))
                    .border(1.dp, HudColors.Border, RoundedCornerShape(6.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (promptInput.isEmpty()) {
                    HudText(text = "Type or dictate...", size = HudType.Body, color = HudColors.TextMuted)
                }
                BasicTextField(
                    value = promptInput,
                    onValueChange = onPromptInputChange,
                    textStyle = TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = HudType.Body,
                        color = HudColors.TextPrimary,
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { submit() }),
                    cursorBrush = SolidColor(HudColors.TextPrimary),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (pendingSendSeconds != null) {
                // A dictated prompt sends itself; this is the window to stop it.
                HudButton(label = "CANCEL ($pendingSendSeconds)", onClick = onCancelPendingSend, alert = true)
            } else {
                HudButton(label = "SEND", onClick = submit, emphasized = true)
            }

            HudButton(
                label = if (isListening) "LISTENING" else "DICTATE",
                onClick = { if (isListening) onStopDictation() else onStartDictation() },
                emphasized = true,
                alert = isListening,
            )

            if (TerminalInteractionLogic.isBusy(agentState)) {
                HudButton(label = "STOP", onClick = onInterrupt, alert = true)
            }
        }
    }
}

/**
 * The glance HUD: one line while the agent is idle or working, a card only
 * when it needs the user. The log and the session controls stay reachable
 * through the orbiter's FULL VIEW.
 */
@Composable
private fun GlanceHudView(
    content: GlancePresentation.Content,
    agentState: String,
    detail: String,
    isListening: Boolean,
    onStartDictation: () -> Unit,
    onStopDictation: () -> Unit,
    onInterrupt: () -> Unit,
    onCancelPendingSend: () -> Unit,
    onOptionSelected: (String) -> Unit,
) {
    val speakButton: @Composable () -> Unit = {
        HudButton(
            label = if (isListening) "LISTENING" else "SPEAK",
            onClick = { if (isListening) onStopDictation() else onStartDictation() },
            emphasized = true,
            alert = isListening,
        )
    }

    when (content) {
        is GlancePresentation.Content.Decision -> {
            var showDetail by remember(content) { mutableStateOf(false) }
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HudText(text = content.title, size = HudType.Title, bold = true, maxLines = 2)
                if (showDetail) {
                    DetailBox(detail = detail, modifier = Modifier.weight(1f).fillMaxWidth())
                } else {
                    HudText(text = content.summary, size = HudType.Body, maxLines = 2)
                    Spacer(modifier = Modifier.weight(1f))
                }
                OptionButtons(options = content.options, onOptionSelected = onOptionSelected)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    speakButton()
                    if (content.hasDetail) {
                        HudButton(
                            label = if (showDetail) "HIDE DETAILS" else "DETAILS",
                            onClick = { showDetail = !showDetail },
                        )
                    }
                }
            }
        }

        else -> {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val (line, isError) = when (content) {
                    is GlancePresentation.Content.StatusLine -> content.text to false
                    is GlancePresentation.Content.Notice -> content.text to content.isError
                    is GlancePresentation.Content.PendingSend -> "SENDING: ${content.text}" to false
                    is GlancePresentation.Content.Decision -> "" to false
                }
                HudText(
                    text = line,
                    size = HudType.Title,
                    bold = true,
                    color = if (isError) HudColors.Alert else HudColors.TextPrimary,
                    maxLines = 2,
                    modifier = Modifier.weight(1f),
                )
                if (content is GlancePresentation.Content.PendingSend) {
                    HudButton(label = "CANCEL (${content.seconds})", onClick = onCancelPendingSend, alert = true)
                } else {
                    speakButton()
                    if (TerminalInteractionLogic.isBusy(agentState)) {
                        HudButton(label = "STOP", onClick = onInterrupt, alert = true)
                    }
                }
            }
        }
    }
}

// ── Shared Sub-Components ───────────────────────────────────────────────────

@Composable
private fun HudText(
    text: String,
    size: androidx.compose.ui.unit.TextUnit,
    modifier: Modifier = Modifier,
    bold: Boolean = false,
    color: Color = HudColors.TextPrimary,
    maxLines: Int = Int.MAX_VALUE,
    textAlign: TextAlign? = null,
) {
    Text(
        text = text,
        modifier = modifier,
        fontFamily = FontFamily.Monospace,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        fontSize = size,
        color = color,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        textAlign = textAlign,
    )
}

/** Every clickable control: at least [HudDimens.MinTarget] tall, so imprecise input can hit it. */
@Composable
private fun HudButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false,
    alert: Boolean = false,
) {
    val accent = if (alert) HudColors.Alert else HudColors.TextPrimary
    val borderColor = when {
        alert -> HudColors.Alert
        emphasized -> HudColors.BorderActive
        else -> HudColors.Border
    }
    Box(
        modifier = modifier
            .defaultMinSize(minWidth = HudDimens.MinTargetWidth, minHeight = HudDimens.MinTarget)
            .clip(RoundedCornerShape(6.dp))
            .background(if (alert) HudColors.AlertBackground else HudColors.CardBackground)
            .border(1.dp, borderColor, RoundedCornerShape(6.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        HudText(text = label, size = HudType.Label, bold = true, color = accent, textAlign = TextAlign.Center)
    }
}

@Composable
private fun HudTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        HudText(text = label.uppercase(), size = HudType.Label)
        Spacer(modifier = Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = HudDimens.MinTarget)
                .background(HudColors.FieldBackground, RoundedCornerShape(6.dp))
                .border(1.dp, HudColors.Border, RoundedCornerShape(6.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(
                    fontFamily = FontFamily.Monospace,
                    fontSize = HudType.Body,
                    color = HudColors.TextPrimary,
                ),
                cursorBrush = SolidColor(HudColors.TextPrimary),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * The session transcript: whole messages rather than raw stream fragments.
 * Agent replies are laid out as headings, paragraphs, lists and preformatted
 * blocks. The view follows new output while it is at the bottom, and stays put
 * once the user scrolls up to read.
 */
@Composable
private fun TranscriptView(transcript: List<TranscriptEntry>, agentState: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.2f), RoundedCornerShape(6.dp))
            .border(1.dp, HudColors.Border, RoundedCornerShape(6.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        if (transcript.isEmpty()) {
            HudText(
                text = when (agentState) {
                    "OFFLINE" -> "SYSTEM OFFLINE\nWorkstation daemon disconnected."
                    "IDLE" -> "CONSOLE READY\nAwaiting instruction stream..."
                    else -> "STREAMING OUTPUT..."
                },
                size = HudType.Body,
                modifier = Modifier.align(Alignment.Center),
                textAlign = TextAlign.Center,
            )
            return@Box
        }

        val rows = remember(transcript) { transcript.flatMap(::transcriptRows) }
        val listState = rememberLazyListState()
        var follow by remember { mutableStateOf(true) }

        LaunchedEffect(listState.isScrollInProgress) {
            if (!listState.isScrollInProgress) follow = !listState.canScrollForward
        }
        LaunchedEffect(rows) {
            if (follow && rows.isNotEmpty()) listState.scrollToItem(rows.lastIndex, Int.MAX_VALUE)
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(rows) { row -> TranscriptRowView(row) }
        }
    }
}

private sealed interface TranscriptRow {
    data class Prompt(val text: String) : TranscriptRow

    data class Note(val text: String) : TranscriptRow

    data class Reply(val block: MarkdownLite.Block) : TranscriptRow
}

private fun transcriptRows(entry: TranscriptEntry): List<TranscriptRow> = when (entry) {
    is TranscriptEntry.User -> listOf(TranscriptRow.Prompt(entry.text))
    is TranscriptEntry.Note -> listOf(TranscriptRow.Note(entry.text))
    is TranscriptEntry.Agent -> MarkdownLite.parse(entry.text).map { TranscriptRow.Reply(it) }
}

private fun spansToText(spans: List<MarkdownLite.Span>): AnnotatedString = buildAnnotatedString {
    spans.forEach { span ->
        val style = SpanStyle(
            fontWeight = if (span.bold) FontWeight.Bold else null,
            background = if (span.code) HudColors.CardBackground else Color.Unspecified,
        )
        withStyle(style) { append(span.text) }
    }
}

@Composable
private fun TranscriptRowView(row: TranscriptRow) {
    when (row) {
        // The user's own prompt, set apart from the reply that follows it.
        is TranscriptRow.Prompt -> Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(HudColors.CardBackground, RoundedCornerShape(6.dp))
                .padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            HudText(text = "YOU  ", size = HudType.Label, bold = true)
            HudText(text = row.text, size = HudType.Body, bold = true)
        }

        is TranscriptRow.Note -> HudText(text = row.text, size = HudType.Label)

        is TranscriptRow.Reply -> when (val block = row.block) {
            is MarkdownLite.Block.Heading -> Text(
                text = spansToText(block.spans),
                style = hudTextStyle(HudType.Title, bold = true),
                modifier = Modifier.padding(top = 6.dp),
            )

            is MarkdownLite.Block.Paragraph -> Text(
                text = spansToText(block.spans),
                style = hudTextStyle(HudType.Body),
            )

            is MarkdownLite.Block.ListItem -> Row(modifier = Modifier.padding(start = (block.depth * 16).dp)) {
                HudText(text = "${block.marker} ", size = HudType.Body)
                Text(text = spansToText(block.spans), style = hudTextStyle(HudType.Body))
            }

            // Code and tables keep their own line breaks; they scroll sideways rather than wrap.
            is MarkdownLite.Block.Preformatted -> Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(HudColors.CardBackground, RoundedCornerShape(4.dp))
                    .horizontalScroll(rememberScrollState())
                    .padding(8.dp),
            ) {
                Text(text = block.text, style = hudTextStyle(HudType.Label), softWrap = false)
            }
        }
    }
}

private fun hudTextStyle(size: androidx.compose.ui.unit.TextUnit, bold: Boolean = false) = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
    fontSize = size,
    color = HudColors.TextPrimary,
)

/** The full request detail. In a diff, the `+` / `-` / `@@` prefixes carry the meaning; colour only reinforces it. */
@Composable
private fun DetailBox(detail: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.3f), RoundedCornerShape(4.dp))
            .border(0.5.dp, HudColors.Border, RoundedCornerShape(4.dp))
            .padding(6.dp),
    ) {
        val lines = detail.split("\n")
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(lines) { line ->
                val color = when {
                    line.startsWith("+") -> HudColors.DiffAdded
                    line.startsWith("-") -> HudColors.DiffRemoved
                    line.startsWith("@@") -> HudColors.DiffHunk
                    else -> HudColors.TextPrimary
                }
                HudText(text = line, size = HudType.Label, color = color)
            }
        }
    }
}

/** Short choices sit side by side; longer ones (e.g. a generated "always allow" label) stack so none is truncated. */
@Composable
private fun OptionButtons(options: List<String>, onOptionSelected: (String) -> Unit) {
    val sideBySide = options.size <= 3 && options.all { it.length <= SHORT_OPTION_MAX_CHARS }
    if (sideBySide) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            options.forEach { option ->
                HudButton(
                    label = option,
                    onClick = { onOptionSelected(option) },
                    modifier = Modifier.weight(1f),
                    emphasized = true,
                )
            }
        }
    } else {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            options.forEach { option ->
                HudButton(
                    label = option,
                    onClick = { onOptionSelected(option) },
                    modifier = Modifier.fillMaxWidth(),
                    emphasized = true,
                )
            }
        }
    }
}

private const val SHORT_OPTION_MAX_CHARS = 12

@Composable
private fun InteractiveInputCard(
    prompt: String,
    detail: String,
    options: List<String>,
    onOptionSelected: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(HudColors.CardBackground, RoundedCornerShape(8.dp))
            .border(1.dp, HudColors.BorderActive, RoundedCornerShape(8.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        HudText(
            text = prompt.ifEmpty { "Authorize agent action" },
            size = HudType.Body,
            bold = true,
            maxLines = 3,
        )

        if (detail.isNotEmpty()) {
            DetailBox(detail = detail, modifier = Modifier.fillMaxWidth().weight(1f))
        } else {
            Spacer(modifier = Modifier.weight(1f))
        }

        OptionButtons(options = options, onOptionSelected = onOptionSelected)
    }
}
