package work.markdownreader.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

class MainActivity : ComponentActivity() {
    private val reader by viewModels<ReaderViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) nightColors else dayColors) {
                ReaderApp(reader)
            }
        }
    }
}

private val dayColors = lightColorScheme(
    primary = Color(0xFF285A49), onPrimary = Color.White,
    primaryContainer = Color(0xFFDAEEE2), onPrimaryContainer = Color(0xFF183A2D),
    background = Color(0xFFF6F8F2), surface = Color(0xFFF6F8F2),
    onSurface = Color(0xFF202B24), onSurfaceVariant = Color(0xFF48584D),
    surfaceVariant = Color(0xFFE7EEE5), outline = Color(0xFF718477),
)

private val nightColors = darkColorScheme(
    primary = Color(0xFFA3D6BA), onPrimary = Color(0xFF12392B),
    primaryContainer = Color(0xFF29483A), onPrimaryContainer = Color(0xFFD9EEE2),
    background = Color(0xFF17201A), surface = Color(0xFF17201A),
    onSurface = Color(0xFFE3EDE3), onSurfaceVariant = Color(0xFFB1C3B3),
    surfaceVariant = Color(0xFF24362B), outline = Color(0xFF829789),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReaderApp(vm: ReaderViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val offline by vm.documents.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val opened = state.document
    val busy = state.progress != null
    val canGoBack = state.settingsOpen || opened != null ||
        state.tab == LibraryTab.SERVER && state.directory.isNotEmpty()
    BackHandler(enabled = canGoBack) { vm.back() }
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it, withDismissAction = true)
            vm.dismissMessage()
        }
    }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when {
                            state.settingsOpen -> "连接设置"
                            opened != null -> opened.title
                            else -> "Markdown 阅读器"
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                navigationIcon = {
                    if (canGoBack) TextButton(onClick = vm::back, enabled = !busy) { Text("返回") }
                },
                actions = {
                    when {
                        state.settingsOpen -> Unit
                        opened != null -> TextButton(onClick = vm::refresh, enabled = !busy) { Text("刷新") }
                        else -> TextButton(onClick = vm::showSettings, enabled = state.loaded && !busy) { Text("设置") }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            state.progress?.let {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(it, Modifier.padding(horizontal = 20.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium)
            }
            when {
                !state.loaded -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                state.settingsOpen -> SettingsScreen(state.settings, busy, vm::saveSettings)
                opened != null -> Column(Modifier.fillMaxSize()) {
                    val cached = remember(opened.cachedAt) {
                        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(opened.cachedAt))
                    }
                    Surface(color = MaterialTheme.colorScheme.surfaceVariant) {
                        Text(
                            "离线副本 · $cached",
                            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    key(opened.serverId, opened.path) {
                        DocumentWebView(opened, vm.snapshotRoot, vm::followLink, Modifier.fillMaxSize())
                    }
                }
                else -> LibraryScreen(state, offline, vm)
            }
        }
    }
    state.pendingFingerprint?.let { request ->
        AlertDialog(
            onDismissRequest = vm::dismissFingerprint,
            title = { Text(if (request.expected.isEmpty()) "核对 SSH 主机指纹" else "SSH 主机指纹已改变") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("${request.settings.sshHost}:${request.settings.sshPort}")
                    SelectionContainer { Text(request.actual, style = MaterialTheme.typography.bodyMedium) }
                    if (request.expected.isEmpty()) {
                        Text("请与服务器管理员提供的指纹核对。确认一致后继续连接。")
                    } else {
                        Text("已保存的指纹")
                        SelectionContainer { Text(request.expected, style = MaterialTheme.typography.bodyMedium) }
                        Text("核对服务器后，可在连接设置里更新指纹。")
                    }
                }
            },
            confirmButton = {
                if (request.expected.isEmpty()) {
                    TextButton(onClick = vm::confirmFingerprint) { Text("指纹一致") }
                }
            },
            dismissButton = { TextButton(onClick = vm::dismissFingerprint) { Text("关闭") } },
        )
    }
}

@Composable
private fun LibraryScreen(state: ReaderState, offline: List<OfflineDocument>, vm: ReaderViewModel) {
    val busy = state.progress != null
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 780.dp).fillMaxWidth().padding(horizontal = 20.dp)) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 20.dp),
            ) {
                Row(Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for ((tab, title) in listOf(LibraryTab.OFFLINE to "离线", LibraryTab.SERVER to "服务器")) {
                        val selected = state.tab == tab
                        Surface(
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.weight(1f).selectable(
                                selected, enabled = !busy, role = Role.Tab, onClick = { vm.selectTab(tab) },
                            ),
                        ) {
                            Box(Modifier.height(44.dp), contentAlignment = Alignment.Center) {
                                Text(title, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
                            }
                        }
                    }
                }
            }
            if (state.tab == LibraryTab.OFFLINE) {
                if (offline.isEmpty()) {
                    LibraryEmpty("离线书架为空", "从服务器打开一篇文档，它会自动保存到这里。") {
                        Button(onClick = { vm.selectTab(LibraryTab.SERVER) }, enabled = !busy) { Text("浏览服务器") }
                    }
                } else {
                    ListCaption("离线文档", "${offline.size} 篇")
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(offline, key = { "${it.serverId}/${it.path}" }) { entry ->
                            EntryCard(entry.title, entry.path, false, !busy) { vm.openSaved(entry) }
                        }
                    }
                }
            } else if (state.settings.sshHost.isBlank()) {
                LibraryEmpty("连接服务器", "填写现有 SSH 连接和 Markdown 服务端口。") {
                    Button(onClick = vm::showSettings, enabled = !busy) { Text("设置连接") }
                }
            } else {
                ListCaption(state.directory.ifBlank { "根目录" }, state.settings.sshHost)
                val entries = state.files
                if (entries == null || entries.isEmpty()) {
                    if (!busy) {
                        LibraryEmpty(
                            if (entries == null) "尚未打开服务器目录" else "目录为空",
                            if (entries == null) "建立 SSH 隧道后即可浏览文档。" else "",
                        ) {
                            if (entries == null) Button(onClick = { vm.openDirectory(state.directory) }) { Text("连接服务器") }
                        }
                    }
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(entries, key = { it.path }) { entry ->
                            EntryCard(entry.name, null, entry.directory, !busy) { vm.openItem(entry) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ListCaption(title: String, detail: String) {
    Row(
        Modifier.fillMaxWidth().padding(bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(detail, Modifier.weight(0.65f, fill = false), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun LibraryEmpty(title: String, description: String, action: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(top = 52.dp, start = 12.dp, end = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ItemGlyph(false, Modifier.size(44.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        if (description.isNotEmpty()) {
            Text(description, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
        action()
    }
}

@Composable
private fun EntryCard(title: String, detail: String?, folder: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button, onClick = onClick),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ItemGlyph(folder, Modifier.size(25.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (detail != null && title != detail) {
                    Text(detail, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun ItemGlyph(folder: Boolean, modifier: Modifier) {
    val tint = MaterialTheme.colorScheme.primary
    Canvas(modifier) {
        val unit = size.minDimension / 24f
        drawRoundRect(tint, Offset(3f * unit, 6f * unit), Size(18f * unit, 14f * unit),
            CornerRadius(2f * unit), style = Stroke(1.6f * unit))
        if (folder) {
            drawLine(tint, Offset(4f * unit, 4f * unit), Offset(11f * unit, 4f * unit), 1.7f * unit, StrokeCap.Round)
        } else {
            for (y in listOf(10f, 14f)) {
                drawLine(tint, Offset(7f * unit, y * unit), Offset(17f * unit, y * unit), 1.4f * unit, StrokeCap.Round)
            }
        }
    }
}

@Composable
private fun SettingsScreen(saved: ServerSettings, busy: Boolean, save: (ServerSettings, Boolean) -> Unit) {
    var draft by remember(saved) { mutableStateOf(saved) }
    var fileMessage by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val importKey = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.buffered()?.use { input ->
                        val bytes = ByteArray(65_537)
                        var size = 0
                        while (size < bytes.size) {
                            val count = input.read(bytes, size, bytes.size - size)
                            if (count < 0) break
                            size += count
                        }
                        require(size in 1 until bytes.size) { "私钥文件为空或超过 64 KB。" }
                        bytes.decodeToString(endIndex = size).also {
                            bytes.fill(0)
                            require("PRIVATE KEY-----" in it) { "请选择 OpenSSH 或 PEM 私钥文件。" }
                        }
                    } ?: error("无法读取私钥文件。")
                }
            }
            result.onSuccess { draft = draft.copy(privateKey = it); fileMessage = null }
                .onFailure { fileMessage = it.message ?: "私钥导入失败。" }
        }
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 640.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("SSH 连接", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            SettingsField("SSH 主机或 IP", draft.sshHost, !busy) { draft = draft.copy(sshHost = it) }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SettingsField("SSH 用户名", draft.sshUser, !busy, Modifier.weight(2f)) { draft = draft.copy(sshUser = it) }
                SettingsField("SSH 端口", draft.sshPort, !busy, Modifier.weight(1f), number = true) {
                    draft = draft.copy(sshPort = it)
                }
            }
            SettingsField("SSH 密码", draft.sshPassword, !busy, secret = true) { draft = draft.copy(sshPassword = it) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { importKey.launch(arrayOf("*/*")) }, enabled = !busy) {
                    Text(if (draft.privateKey.isEmpty()) "导入 SSH 私钥" else "更换 SSH 私钥")
                }
                if (draft.privateKey.isNotEmpty()) {
                    TextButton(onClick = { draft = draft.copy(privateKey = "", keyPassphrase = "") }, enabled = !busy) { Text("移除") }
                }
            }
            fileMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (draft.privateKey.isNotEmpty()) {
                SettingsField("私钥口令（如有）", draft.keyPassphrase, !busy, secret = true) {
                    draft = draft.copy(keyPassphrase = it)
                }
            }
            SettingsField("SSH 主机指纹（可首次连接时核对）", draft.fingerprint, !busy) {
                draft = draft.copy(fingerprint = it)
            }
            HorizontalDivider(Modifier.padding(vertical = 5.dp))
            Text("Markdown 服务", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SettingsField("目标主机", draft.targetHost, !busy, Modifier.weight(2f)) { draft = draft.copy(targetHost = it) }
                SettingsField("目标端口", draft.targetPort, !busy, Modifier.weight(1f), number = true) {
                    draft = draft.copy(targetPort = it)
                }
            }
            SettingsField("阅读服务密码", draft.readerPassword, !busy, secret = true) {
                draft = draft.copy(readerPassword = it)
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("在此设备记住凭据")
                Switch(checked = draft.rememberCredentials, enabled = !busy,
                    onCheckedChange = { draft = draft.copy(rememberCredentials = it) })
            }
            Spacer(Modifier.height(2.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { save(draft, true) }, enabled = !busy) { Text("保存并连接") }
                OutlinedButton(onClick = { save(draft, false) }, enabled = !busy) { Text("保存") }
            }
        }
    }
}

@Composable
private fun SettingsField(
    label: String,
    value: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    secret: Boolean = false,
    number: Boolean = false,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        singleLine = true,
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            keyboardType = when {
                secret -> KeyboardType.Password
                number -> KeyboardType.Number
                else -> KeyboardType.Ascii
            },
        ),
    )
}
