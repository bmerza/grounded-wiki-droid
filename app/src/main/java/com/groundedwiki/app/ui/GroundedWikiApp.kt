package com.groundedwiki.app.ui

import android.content.Intent
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Switch
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.groundedwiki.app.AppSettings
import com.groundedwiki.app.data.AnswerUnit
import com.groundedwiki.app.data.ChatStore
import com.groundedwiki.app.data.SavedChat
import com.groundedwiki.app.data.AskResponse
import com.groundedwiki.app.data.ChatMessage
import com.groundedwiki.app.data.NearbyArticle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroundedWikiApp(
    settings: AppSettings,
    chatStore: ChatStore,
    onDevice: com.groundedwiki.app.ondevice.OnDeviceZimEngine,
) {
    val vm: ChatViewModel = viewModel(factory = ChatViewModelFactory(settings, chatStore, onDevice))
    val readerUrl = vm.readerUrl

    if (readerUrl != null) {
        ReaderScreen(
            url = readerUrl,
            onBack = vm::closeReader,
            onDevice = vm.isOnDevice(),
            engine = vm.localEngine(),
            zimUri = vm.selectedZimUri(),
        )
        return
    }

    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showAbout by rememberSaveable { mutableStateOf(false) }
    var showSaved by rememberSaveable { mutableStateOf(false) }
    var selectedTab by rememberSaveable { mutableStateOf("chat") }
    var menuOpen by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    if (showSettings) {
        SettingsDialog(
            current = vm.baseUrl,
            selectedZimName = vm.selectedZimName,
            useOnDevice = vm.useOnDevice,
            onDismiss = { showSettings = false },
            onSave = {
                vm.updateBaseUrl(it)
                vm.saveBaseUrl()
                showSettings = false
            },
            onZimPicked = { name, uri -> vm.selectZim(name, uri) },
            onClearZim = { vm.clearZim() },
            onUseOnDeviceChange = { vm.setOnDeviceMode(it) },
            onUseLocalPath = { vm.useLocalPath(it) },
        )
    }
    if (showAbout) {
        AboutDialog(onDismiss = { showAbout = false })
    }
    if (showSaved) {
        SavedChatsDialog(
            chats = vm.savedChats,
            onDismiss = { showSaved = false },
            onLoad = { vm.loadChat(it); selectedTab = "chat"; showSaved = false },
            onDelete = { vm.deleteChat(it) },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Grounded Wiki", style = MaterialTheme.typography.titleLarge)
                        val status = when {
                            vm.health != null -> "Connected · ${vm.health?.archive?.title ?: "archive"}"
                            vm.onDeviceBusy -> "Preparing local ZIM…"
                            vm.healthError != null -> "Not connected"
                            else -> "Checking connection…"
                        }
                        Text(
                            status,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                actions = {
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = "Menu")
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("Reconnect") },
                                leadingIcon = { Icon(Icons.Default.Refresh, contentDescription = null) },
                                onClick = { menuOpen = false; vm.refreshHealth() },
                            )
                            DropdownMenuItem(
                                text = { Text("Settings") },
                                leadingIcon = { Icon(Icons.Default.Settings, contentDescription = null) },
                                onClick = { menuOpen = false; showSettings = true },
                            )
                            DropdownMenuItem(
                                text = { Text("About") },
                                leadingIcon = { Icon(Icons.Default.Info, contentDescription = null) },
                                onClick = { menuOpen = false; showAbout = true },
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == "chat",
                    onClick = { selectedTab = "chat" },
                    icon = { Icon(if (selectedTab == "chat") Icons.Filled.ChatBubble else Icons.Outlined.ChatBubbleOutline, contentDescription = null) },
                    label = { Text("Chat") },
                )
                NavigationBarItem(
                    selected = false,
                    onClick = { vm.newChat(); selectedTab = "chat" },
                    icon = { Icon(Icons.Outlined.AddComment, contentDescription = null) },
                    label = { Text("New") },
                )
                NavigationBarItem(
                    selected = false,
                    onClick = {
                        val saved = vm.messages.isNotEmpty()
                        if (saved) {
                            vm.saveCurrentChat()
                            scope.launch { snackbar.showSnackbar("Chat saved") }
                        } else {
                            scope.launch { snackbar.showSnackbar("No messages to save") }
                        }
                        selectedTab = "chat"
                    },
                    icon = { Icon(Icons.Outlined.BookmarkAdd, contentDescription = null) },
                    label = { Text("Save") },
                )
                NavigationBarItem(
                    selected = selectedTab == "saved",
                    onClick = { vm.refreshSavedChats(); showSaved = true },
                    icon = { Icon(if (selectedTab == "saved") Icons.Filled.Bookmarks else Icons.Outlined.Bookmarks, contentDescription = null) },
                    label = { Text("Saved") },
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { inner ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
                .imePadding(),
        ) {
            SnapshotBar(vm = vm)
            MessageList(
                messages = vm.messages,
                isSending = vm.isSending,
                healthError = vm.healthError,
                isOnDevice = vm.isOnDevice(),
                onExample = vm::sendQuestion,
                onOpenReader = vm::openReader,
                resolve = vm::resolve,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            )
            Composer(
                value = vm.input,
                enabled = !vm.isSending,
                onValueChange = { vm.input = it },
                onSend = { vm.sendQuestion() },
            )
        }
    }
}

@Composable
private fun SnapshotBar(vm: ChatViewModel) {
    val health = vm.health
    val err = vm.healthError
    val zim = vm.selectedZimName
    val base = if (health != null) {
        val a = health.archive
        val mode = if (vm.isOnDevice()) "On-device" else "Server"
        "$mode · Verbatim answers only · ${a.flavour.ifBlank { "archive" }} · snapshot ${a.snapshotDate.ifBlank { "unknown" }}"
    } else if (vm.onDeviceBusy) {
        "Preparing local ZIM (first run copies it into app storage)…"
    } else if (err != null) {
        val prefix = if (vm.isOnDevice()) "On-device" else "Server"
        "$prefix: $err"
    } else {
        if (vm.isOnDevice()) "On-device mode · select a local ZIM in Settings"
        else "Verbatim answers only · connect to a running Grounded Wiki server"
    }
    val text = if (zim.isNotBlank() && health == null && !vm.isOnDevice()) "$base · ZIM: $zim" else base
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun MessageList(
    messages: List<ChatMessage>,
    isSending: Boolean,
    healthError: String?,
    isOnDevice: Boolean,
    onExample: (String) -> Unit,
    onOpenReader: (String) -> Unit,
    resolve: (String) -> String,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(messages.size, isSending) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.size - 1)
    }

    LazyColumn(
        state = listState,
        modifier = modifier.padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { Spacer(Modifier.height(4.dp)) }
        if (messages.isEmpty()) {
            item {
                EmptyState(healthError = healthError, isOnDevice = isOnDevice, onExample = onExample)
            }
        }
        items(messages, key = { it.id }) { message ->
            when (message.role) {
                ChatMessage.Role.USER -> UserBubble(message.text)
                ChatMessage.Role.ASSISTANT -> AssistantMessage(
                    message = message,
                    onOpenReader = onOpenReader,
                    resolve = resolve,
                )
            }
        }
        if (isSending) {
            item { LoadingBubble() }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmptyState(healthError: String?, isOnDevice: Boolean, onExample: (String) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 24.dp, horizontal = 8.dp),
    ) {
        Text(
            "Ask a question. Get a cited quote.",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Answers are verbatim passages from the configured Wikipedia snapshot. " +
                "No generation, no paraphrase. If the archive can't support an answer, the app refuses.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (healthError != null) {
            Spacer(Modifier.height(12.dp))
            Text(
                if (isOnDevice) "$healthError. Choose a valid local ZIM in Settings."
                else "Server: $healthError. Check Settings (emulator uses http://10.0.2.2:8080).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Spacer(Modifier.height(16.dp))
        Text("Try an example:", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val examples = listOf(
                "What dose of aspirin is taken during a heart attack?",
                "What are the side effects of ibuprofen?",
                "What causes high blood pressure?",
                "How is type 2 diabetes treated?",
            )
            examples.forEach { ex ->
                AssistChip(onClick = { onExample(ex) }, label = { Text(ex, maxLines = 2, overflow = TextOverflow.Ellipsis) })
            }
        }
    }
}

@Composable
private fun UserBubble(text: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.85f)
                .clip(RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp))
                .background(MaterialTheme.colorScheme.primaryContainer)
                .padding(12.dp),
        ) {
            Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}

@Composable
private fun LoadingBubble() {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(8.dp)) {
        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
        Spacer(Modifier.width(10.dp))
        Text("Searching the archive…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun AssistantMessage(
    message: ChatMessage,
    onOpenReader: (String) -> Unit,
    resolve: (String) -> String,
) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val err = message.error
        val answer = message.answer
        when {
            err != null -> ErrorCard(err)
            answer != null -> AnswerCard(answer = answer, onOpenReader = onOpenReader, resolve = resolve)
            else -> ErrorCard("Empty response.")
        }
    }
}

@Composable
private fun ErrorCard(message: String) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            message,
            modifier = Modifier.padding(12.dp),
            color = MaterialTheme.colorScheme.onErrorContainer,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun AnswerCard(answer: AskResponse, onOpenReader: (String) -> Unit, resolve: (String) -> String) {
    if (answer.refused) {
        RefusalCard(answer = answer, onOpenReader = onOpenReader)
    } else {
        Text(
            "Verbatim from the archive (not generated):",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        answer.units.forEachIndexed { index, unit ->
            UnitCard(unit = unit, index = index + 1, onOpenReader = onOpenReader, resolve = resolve)
        }
    }
    AttributionFooter(answer)
}

@Composable
private fun RefusalCard(answer: AskResponse, onOpenReader: (String) -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Can't answer from this archive", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
                prettyReason(answer.reason),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "I won't guess or paraphrase. Try rephrasing, or open a nearby article.",
                style = MaterialTheme.typography.bodySmall,
                fontStyle = FontStyle.Italic,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (answer.nearby.isNotEmpty()) {
                HorizontalDivider()
                Text("Nearby articles", style = MaterialTheme.typography.labelLarge)
                answer.nearby.forEach { article ->
                    NearbyRow(article = article, onOpenReader = onOpenReader)
                }
            }
        }
    }
}

@Composable
private fun NearbyRow(article: NearbyArticle, onOpenReader: (String) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpenReader(article.url.ifBlank { "/article/${article.path}" }) }
            .padding(vertical = 6.dp)
    ) {
        Text(article.title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)
        if (article.snippet.isNotBlank()) {
            Text(article.snippet, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun UnitCard(unit: AnswerUnit, index: Int, onOpenReader: (String) -> Unit, resolve: (String) -> String) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Source $index",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    sourceLabel(unit),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                unit.text,
                style = MaterialTheme.typography.bodyLarge,
            )
            if (unit.formulas.isNotEmpty()) {
                unit.formulas.forEach { formula -> FormulaBlock(formula = formula, resolve = resolve) }
            }
            if (unit.table != null) {
                TableBlock(table = unit.table)
            }
            if (unit.images.isNotEmpty()) {
                unit.images.forEach { image ->
                    AnswerImageBlock(image = image, resolve = resolve)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { onOpenReader(unit.citation.url) }) {
                    Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Open in reader")
                }
                Text(
                    "snapshot ${unit.citation.snapshotDate.ifBlank { "?" }}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun FormulaBlock(formula: com.groundedwiki.app.data.AnswerFormula, resolve: (String) -> String) {
    val media = formula.media
    if (media != null && media.url.isNotBlank()) {
        AsyncImage(
            model = resolve(media.url),
            contentDescription = media.alt.ifBlank { formula.alt.ifBlank { "Formula" } },
            modifier = Modifier
                .fillMaxWidth()
                .height(80.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentScale = ContentScale.Fit,
        )
    } else if (formula.tex.isNotBlank()) {
        Text(
            formula.tex,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier
                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(6.dp))
                .padding(8.dp),
        )
    }
}

@Composable
private fun TableBlock(table: com.groundedwiki.app.data.AnswerTable) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (table.caption.isNotBlank()) {
                Text(table.caption, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            }
            val headers = table.headers.lastOrNull().orEmpty()
            if (headers.isNotEmpty()) {
                headers.forEachIndexed { i, h ->
                    val v = table.cells.getOrNull(i).orEmpty()
                    if (h.isNotBlank() || v.isNotBlank()) {
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Text(h, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                            Text(v, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        }
                    }
                }
            } else {
                Text(table.cells.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun AnswerImageBlock(image: com.groundedwiki.app.data.AnswerImage, resolve: (String) -> String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        AsyncImage(
            model = resolve(image.url),
            contentDescription = image.alt.ifBlank { image.caption.ifBlank { "Archive image" } },
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentScale = ContentScale.Fit,
        )
        val caption = image.caption.ifBlank { image.alt }
        if (caption.isNotBlank()) {
            Text(caption, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val license = image.license.ifBlank { "unknown" }
        Text(
            "License: $license (archive metadata may be incomplete)",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun AttributionFooter(answer: AskResponse) {
    val snap = answer.snapshot
    Text(
        "Source: ${snap.title.ifBlank { "Wikipedia" }} · ${snap.date} · ${snap.archive}. " +
            "Verbatim excerpt; not medical advice.",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
    )
}

private fun sourceLabel(unit: AnswerUnit): String {
    val c = unit.citation
    return if (c.section.isNotBlank() && c.section != c.article) "${c.article} › ${c.section}" else c.article
}

private fun prettyReason(reason: String?): String = when (reason) {
    "empty_query" -> "That question has no searchable content words."
    "no_results" -> "The archive has no article matching those words."
    "off_topic" -> "The closest articles are not about this question, so I won't quote them."
    "low_coverage" -> "No single passage covers enough of the question to quote it safely."
    "low_score" -> "The best passage is too weak to support an answer."
    "no_matching_units" -> "No citable passage in the matching articles answers this."
    else -> "I couldn't find a passage I can quote without guessing."
}

@Composable
private fun Composer(
    value: String,
    enabled: Boolean,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit,
) {
    Surface(shadowElevation = 2.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.weight(1f),
                placeholder = { Text("Ask a question about the archive…") },
                maxLines = 4,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { onSend() }),
                shape = RoundedCornerShape(16.dp),
            )
            Spacer(Modifier.width(8.dp))
            IconButton(onClick = onSend, enabled = enabled && value.isNotBlank()) {
                Icon(
                    Icons.AutoMirrored.Filled.Send,
                    contentDescription = "Send",
                    tint = if (enabled && value.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SavedChatsDialog(
    chats: List<SavedChat>,
    onDismiss: () -> Unit,
    onLoad: (SavedChat) -> Unit,
    onDelete: (String) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Saved chats") },
        text = {
            if (chats.isEmpty()) {
                Text("No saved chats yet. Use the save icon to keep the current conversation.")
            } else {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    chats.forEach { chat ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f).clickable { onLoad(chat) }.padding(vertical = 6.dp)
                            ) {
                                Text(chat.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                val meta = listOfNotNull(chat.archiveTitle.ifBlank { null }, java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault()).format(java.util.Date(chat.createdAt))).joinToString(" · ")
                                Text(meta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { onDelete(chat.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete chat")
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun SettingsDialog(
    current: String,
    selectedZimName: String,
    useOnDevice: Boolean,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    onZimPicked: (String, String) -> Unit,
    onClearZim: () -> Unit,
    onUseOnDeviceChange: (Boolean) -> Unit,
    onUseLocalPath: (String) -> Unit,
) {
    var value by rememberSaveable(current) { mutableStateOf(current) }
    val context = LocalContext.current
    val pickZim = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            } catch (_: Exception) {
                // Best effort; some providers don't grant persistable permissions.
            }
            val name = context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
            } ?: uri.lastPathSegment ?: "selected.zim"
            onZimPicked(name, uri.toString())
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Server & ZIM") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                Text(
                    "URL of a running Grounded Wiki server. The Android emulator reaches your host machine at 10.0.2.2.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = { Text("Base URL") },
                    singleLine = true,
                    placeholder = { Text("http://10.0.2.2:8080") },
                )
                HorizontalDivider()
                Text("Local ZIM / on-device mode", style = MaterialTheme.typography.titleSmall)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Read ZIM on-device (no server)", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    androidx.compose.material3.Switch(checked = useOnDevice, onCheckedChange = onUseOnDeviceChange)
                }
                Text(
                    if (useOnDevice)
                        "On-device mode reads the selected ZIM directly on this device. Answers are still verbatim extracts (not generated), but retrieval is simpler than the server."
                    else
                        "Server mode: pick a local .zim for testing, run the Grounded Wiki server with it, then connect to it here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (selectedZimName.isNotBlank()) {
                    Text(
                        "Selected: $selectedZimName",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    if (!useOnDevice) {
                        Text(
                            "Start server: grounded-wiki --zim <path-to-${selectedZimName}> --host 0.0.0.0 --port 8080",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    Text(
                        "No ZIM selected.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { pickZim.launch(arrayOf("*/*")) }) { Text("Choose ZIM") }
                    if (selectedZimName.isNotBlank()) {
                        TextButton(onClick = onClearZim) { Text("Clear") }
                    }
                }
                if (useOnDevice) {
                    HorizontalDivider()
                    Text("Or use a device file path", style = MaterialTheme.typography.labelLarge)
                    var localPath by rememberSaveable { mutableStateOf("/storage/emulated/0/Download/wiki/wikipedia_en_medicine_maxi_2026-10.zim") }
                    OutlinedTextField(
                        value = localPath,
                        onValueChange = { localPath = it },
                        label = { Text("ZIM file path") },
                        singleLine = true,
                    )
                    TextButton(onClick = { onUseLocalPath(localPath.trim()) }) { Text("Use this path") }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(value) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun AboutDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("About Grounded Wiki") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                Text("Answers are verbatim passages copied from a Wikipedia ZIM archive. No LLM, no generation, no paraphrase.")
                Text("If a sentence cannot be supported by a cited source, it is not shown. Refusals are intentional.")
                Text("Images are served from the archive; per-file license metadata may be missing and is shown as unknown.")
                Text("Article text is CC BY-SA from the configured Wikipedia snapshot. Not medical advice.")
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                Text("grounded-wiki-droid", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Text("Copyright © 2026 Bogdan Merza. Released under GNU General Public License v3.0.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReaderScreen(
    url: String,
    onBack: () -> Unit,
    onDevice: Boolean = false,
    engine: com.groundedwiki.app.ondevice.OnDeviceZimEngine? = null,
    zimUri: String = "",
) {
    val context = LocalContext.current
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (onDevice) "Local ZIM reader" else "Archive reader", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (!onDevice) {
                        TextButton(onClick = {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }) { Text("Open browser") }
                    }
                },
            )
        }
    ) { inner ->
        AndroidView(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = false
                    settings.domStorageEnabled = false
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): android.webkit.WebResourceResponse? {
                            if (!onDevice) return null
                            val uri = request.url
                            if (uri.scheme != "zim" || engine == null || zimUri.isBlank()) return null
                            return runCatching {
                                val host = uri.host ?: ""
                                val path = uri.path?.trimStart('/') ?: ""
                                if (host == "asset") {
                                    val bytes = engine.readAsset(zimUri, path) ?: return null
                                    val mime = engine.assetMime(zimUri, path)
                                    android.webkit.WebResourceResponse(mime, null, bytes.inputStream())
                                } else {
                                    null
                                }
                            }.getOrNull()
                        }

                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                            val uri = request.url
                            val target = uri.toString()
                            if (onDevice) {
                                if (uri.scheme == "zim") {
                                    val path = uri.path?.trimStart('/').orEmpty()
                                    if (uri.host == "article") {
                                        val html = runCatching { engine?.readArticleHtml(zimUri, path) ?: "Not found" }.getOrDefault("Not found")
                                        view.loadDataWithBaseURL("zim://local/", html, "text/html", "utf-8", target)
                                        return true
                                    }
                                    return true
                                }
                                if (target.startsWith("http://") || target.startsWith("https://")) {
                                    ctx.startActivity(Intent(Intent.ACTION_VIEW, uri))
                                    return true
                                }
                                return true
                            }
                            // server mode
                            return if (target.startsWith("http://") || target.startsWith("https://")) {
                                val baseHost = Uri.parse(url).host
                                if (uri.host == baseHost) {
                                    false
                                } else {
                                    ctx.startActivity(Intent(Intent.ACTION_VIEW, uri))
                                    true
                                }
                            } else {
                                true
                            }
                        }
                    }
                    if (onDevice) {
                        val path = Uri.parse(url).path?.trimStart('/').orEmpty().substringAfter("article/")
                        val html = runCatching { engine?.readArticleHtml(zimUri, Uri.decode(path)) ?: "Select a ZIM" }.getOrDefault("Error loading article")
                        loadDataWithBaseURL("zim://local/", html, "text/html", "utf-8", url)
                    } else {
                        loadUrl(url)
                    }
                }
            },
            update = { webView ->
                if (onDevice) {
                    // handled by factory; no-op to avoid reload loops
                } else if (webView.url != url) webView.loadUrl(url)
            },
        )
    }
}

class ChatViewModelFactory(
    private val settings: AppSettings,
    private val chatStore: ChatStore,
    private val onDevice: com.groundedwiki.app.ondevice.OnDeviceZimEngine,
) : androidx.lifecycle.ViewModelProvider.Factory {
    override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(ChatViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return ChatViewModel(settings, chatStore, localEngine = onDevice) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
