package work.markdownreader.android

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class LibraryTab { OFFLINE, SERVER }

internal data class PendingFingerprint(
    val settings: ServerSettings,
    val actual: String,
    val expected: String,
    val retry: () -> Unit,
)

internal data class ReaderState(
    val tab: LibraryTab = LibraryTab.OFFLINE,
    val settings: ServerSettings = ServerSettings(),
    val settingsOpen: Boolean = false,
    val loaded: Boolean = false,
    val directory: String = "",
    val files: List<RemoteItem>? = null,
    val document: OfflineDocument? = null,
    val progress: String? = null,
    val message: String? = null,
    val pendingFingerprint: PendingFingerprint? = null,
)

internal class ReaderViewModel(application: Application) : AndroidViewModel(application) {
    private val settingsStore = SettingsStore(application)
    private val offline = OfflineDocuments(application)
    private val mutable = MutableStateFlow(ReaderState())
    val state = mutable.asStateFlow()
    val documents = offline.documents
        .catch {
            update { copy(message = "无法读取离线书架。") }
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val snapshotRoot = offline.root

    init {
        viewModelScope.launch {
            val settings = withContext(Dispatchers.IO) { settingsStore.read() }
            try {
                offline.tidy()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                update { copy(message = "无法检查离线副本，请检查设备存储。") }
            }
            update { copy(settings = settings, loaded = true) }
        }
    }

    fun selectTab(tab: LibraryTab) {
        if (state.value.progress != null) return
        update { copy(tab = tab, message = null) }
        val current = state.value
        if (tab == LibraryTab.SERVER && current.files == null && current.settings.sshHost.isNotBlank()) {
            openDirectory(current.directory)
        }
    }

    fun showSettings() = update { copy(settingsOpen = true, message = null) }

    fun saveSettings(proposed: ServerSettings, connect: Boolean) {
        val normalized = try {
            proposed.validated()
        } catch (error: IllegalArgumentException) {
            update { copy(message = error.message) }
            return
        }
        runAction("正在保存连接设置…", normalized, retry = { openDirectory(state.value.directory) }) {
            withContext(Dispatchers.IO) { settingsStore.save(normalized) }
            val sameServer = state.value.settings.id == normalized.id &&
                state.value.settings.fingerprint == normalized.fingerprint
            update {
                copy(
                    settings = normalized,
                    settingsOpen = false,
                    tab = LibraryTab.SERVER,
                    directory = if (sameServer) directory else "",
                    files = if (sameServer) files else null,
                )
            }
            if (connect) {
                update { copy(progress = "正在连接服务器…") }
                val path = state.value.directory
                val items = offline.list(normalized, path)
                update { copy(files = items, message = "服务器已连接。") }
            }
        }
    }

    fun openDirectory(path: String) {
        val settings = currentSettings() ?: return
        runAction("正在读取目录…", settings, retry = { openDirectory(path) }) {
            val items = offline.list(settings, path)
            update { copy(directory = path, files = items) }
        }
    }

    fun openItem(item: RemoteItem) {
        if (item.directory) {
            openDirectory(item.path)
        } else {
            val settings = currentSettings() ?: return
            runAction("正在打开文档…", settings, retry = { openItem(item) }) {
                val document = offline.find(settings.id, item.path) ?: run {
                    update { copy(progress = "正在保存正文和图片…") }
                    offline.download(settings, item.path, item.name)
                }
                update { copy(document = document) }
            }
        }
    }

    fun openSaved(document: OfflineDocument) {
        runAction("正在打开离线文档…") {
            val saved = offline.find(document.serverId, document.path)
                ?: error("本地文档文件缺失，请从服务器重新打开。")
            update { copy(document = saved) }
        }
    }

    fun followLink(path: String) {
        val document = state.value.document ?: return
        val settings = state.value.settings
        runAction("正在打开链接文档…", settings, retry = { followLink(path) }) {
            val linked = offline.find(document.serverId, path) ?: run {
                check(settings.id == document.serverId) { "请切换到此文档所属的服务器。" }
                offline.download(settings, path, path.substringAfterLast('/'))
            }
            update { copy(document = linked) }
        }
    }

    fun refresh() {
        val document = state.value.document ?: return
        val settings = currentSettings() ?: return
        if (document.serverId != settings.id) {
            update { copy(message = "请切换到此文档所属的服务器再刷新。") }
            return
        }
        runAction("正在刷新当前文档…", settings, retry = ::refresh) {
            val refreshed = offline.download(settings, document.path, document.title)
            update { copy(document = refreshed, message = "已更新当前文档的离线副本。") }
        }
    }

    fun back() {
        if (state.value.progress != null) return
        val current = state.value
        when {
            current.settingsOpen -> update { copy(settingsOpen = false, message = null) }
            current.document != null -> update { copy(document = null, message = null) }
            current.tab == LibraryTab.SERVER && current.directory.isNotEmpty() ->
                openDirectory(current.directory.substringBeforeLast('/', ""))
            else -> selectTab(LibraryTab.OFFLINE)
        }
    }

    fun dismissFingerprint() = update { copy(pendingFingerprint = null) }

    fun confirmFingerprint() {
        val pending = state.value.pendingFingerprint ?: return
        if (pending.expected.isNotEmpty()) return
        val confirmed = pending.settings.copy(fingerprint = pending.actual)
        update { copy(pendingFingerprint = null) }
        runAction("正在保存 SSH 指纹…", afterSuccess = pending.retry) {
            withContext(Dispatchers.IO) { settingsStore.save(confirmed) }
            update { copy(settings = confirmed) }
        }
    }

    fun dismissMessage() = update { copy(message = null) }

    private fun currentSettings(): ServerSettings? {
        val settings = state.value.settings
        if (settings.sshHost.isNotBlank()) return settings
        showSettings()
        return null
    }

    private inline fun update(transform: ReaderState.() -> ReaderState) {
        mutable.value = mutable.value.transform()
    }

    private fun runAction(
        progress: String,
        settings: ServerSettings? = null,
        retry: () -> Unit = {},
        afterSuccess: (() -> Unit)? = null,
        operation: suspend () -> Unit,
    ) {
        if (state.value.progress != null) return
        update { copy(progress = progress, message = null) }
        viewModelScope.launch {
            var completed = false
            try {
                operation()
                completed = true
            } catch (confirmation: HostKeyConfirmation) {
                val attempted = settings ?: state.value.settings
                update {
                    copy(
                        pendingFingerprint = PendingFingerprint(attempted, confirmation.actual, confirmation.expected, retry),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                update { copy(message = failure.message ?: "操作失败，请重试。") }
            } finally {
                update { copy(progress = null) }
            }
            if (completed) afterSuccess?.invoke()
        }
    }
}
