package com.groundedwiki.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.groundedwiki.app.AppSettings
import com.groundedwiki.app.data.AppUrl
import com.groundedwiki.app.data.ChatMessage
import com.groundedwiki.app.data.ChatStore
import com.groundedwiki.app.data.GroundedWikiApi
import com.groundedwiki.app.data.HealthResponse
import com.groundedwiki.app.data.SavedChat
import com.groundedwiki.app.data.SavedMessage
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

class ChatViewModel(
    private val settings: AppSettings,
    private val store: ChatStore,
    private val api: GroundedWikiApi = GroundedWikiApi(),
    private val localEngine: com.groundedwiki.app.ondevice.OnDeviceZimEngine? = null,
) : ViewModel() {
    private val ids = AtomicLong(0L)

    var baseUrl by mutableStateOf(settings.getBaseUrl())
        private set
    var selectedZimName by mutableStateOf(settings.getSelectedZimName())
        private set
    var selectedZimUri by mutableStateOf(settings.getSelectedZimUri())
        private set
    var useOnDevice by mutableStateOf(settings.getUseOnDevice())
        private set
    var onDeviceBusy by mutableStateOf(false)
        private set
    var input by mutableStateOf("")
    var isSending by mutableStateOf(false)
        private set
    var health by mutableStateOf<HealthResponse?>(null)
        private set
    var healthError by mutableStateOf<String?>(null)
        private set
    var readerUrl by mutableStateOf<String?>(null)
        private set

    val messages = mutableStateListOf<ChatMessage>()
    val savedChats = mutableStateListOf<SavedChat>()

    init {
        refreshSavedChats()
        refreshHealth()
    }

    fun updateBaseUrl(value: String) {
        baseUrl = value
    }

    fun saveBaseUrl() {
        val normalized = AppSettings.normalizeBaseUrl(baseUrl)
        baseUrl = normalized
        settings.setBaseUrl(normalized)
        refreshHealth()
    }

    fun selectZim(name: String, uri: String) {
        selectedZimName = name
        selectedZimUri = uri
        settings.setSelectedZim(name, uri)
        if (useOnDevice) refreshHealth()
    }

    fun useLocalPath(path: String) {
        val name = path.substringAfterLast('/')
        selectZim(name, path)
        if (!useOnDevice) setOnDeviceMode(true)
    }

    fun clearZim() {
        selectedZimName = ""
        selectedZimUri = ""
        settings.clearSelectedZim()
        if (useOnDevice) {
            health = null
            healthError = "Select a local ZIM file"
        }
    }

    fun setOnDeviceMode(enabled: Boolean) {
        useOnDevice = enabled
        settings.setUseOnDevice(enabled)
        refreshHealth()
    }

    fun refreshHealth() {
        viewModelScope.launch {
            healthError = null
            if (useOnDevice) {
                val engine = localEngine
                val uri = selectedZimUri
                if (engine == null) {
                    health = null
                    healthError = "On-device engine unavailable"
                    return@launch
                }
                if (uri.isBlank()) {
                    health = null
                    healthError = "Select a local ZIM file"
                    return@launch
                }
                onDeviceBusy = true
                runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { engine.health(uri) } }
                    .onSuccess { health = it }
                    .onFailure {
                        health = null
                        healthError = it.message ?: "Could not open ZIM"
                    }
                onDeviceBusy = false
            } else {
                runCatching { api.health(baseUrl) }
                    .onSuccess { health = it }
                    .onFailure {
                        health = null
                        healthError = it.message ?: "Could not reach server"
                    }
            }
        }
    }

    fun refreshSavedChats() {
        savedChats.clear()
        savedChats.addAll(store.list())
    }

    fun saveCurrentChat() {
        if (messages.isEmpty()) return
        val title = messages.firstOrNull { it.role == ChatMessage.Role.USER }?.text
            ?.take(80)
            ?.ifBlank { "Saved chat" }
            ?: "Saved chat"
        val saved = SavedChat(
            title = title,
            baseUrl = settings.getBaseUrl(),
            archiveTitle = health?.archive?.title.orEmpty(),
            messages = messages.map { m ->
                SavedMessage(
                    role = if (m.role == ChatMessage.Role.USER) "user" else "assistant",
                    text = m.text,
                    answer = m.answer,
                    error = m.error,
                )
            },
        )
        store.save(saved)
        refreshSavedChats()
    }

    fun loadChat(chat: SavedChat) {
        messages.clear()
        chat.messages.forEach { m ->
            val role = if (m.role == "user") ChatMessage.Role.USER else ChatMessage.Role.ASSISTANT
            messages.add(
                ChatMessage(
                    id = ids.incrementAndGet(),
                    role = role,
                    text = m.text,
                    answer = m.answer,
                    error = m.error,
                )
            )
        }
    }

    fun deleteChat(id: String) {
        store.delete(id)
        refreshSavedChats()
    }

    fun newChat() {
        messages.clear()
    }

    fun sendQuestion(question: String = input) {
        val q = question.trim()
        if (q.isEmpty() || isSending) return
        input = ""
        messages.add(ChatMessage(id = ids.incrementAndGet(), role = ChatMessage.Role.USER, text = q))
        isSending = true
        viewModelScope.launch {
            val result = runCatching {
                if (useOnDevice) {
                    val engine = localEngine ?: error("On-device engine unavailable")
                    val uri = selectedZimUri
                    if (uri.isBlank()) error("Select a local ZIM file in Settings")
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { engine.ask(uri, q) }
                } else {
                    api.ask(baseUrl, q)
                }
            }
            result
                .onSuccess { answer ->
                    messages.add(
                        ChatMessage(
                            id = ids.incrementAndGet(),
                            role = ChatMessage.Role.ASSISTANT,
                            text = q,
                            answer = answer,
                        )
                    )
                }
                .onFailure { err ->
                    messages.add(
                        ChatMessage(
                            id = ids.incrementAndGet(),
                            role = ChatMessage.Role.ASSISTANT,
                            text = q,
                            error = err.message ?: "Request failed",
                        )
                    )
                }
            isSending = false
        }
    }

    fun openReader(pathOrUrl: String) {
        readerUrl = if (useOnDevice) pathOrUrl else AppUrl.resolve(baseUrl, pathOrUrl)
    }

    fun closeReader() {
        readerUrl = null
    }

    fun resolve(pathOrUrl: String): String = if (useOnDevice) pathOrUrl else AppUrl.resolve(baseUrl, pathOrUrl)

    fun isOnDevice(): Boolean = useOnDevice
    fun localEngine(): com.groundedwiki.app.ondevice.OnDeviceZimEngine? = localEngine
    fun selectedZimUri(): String = selectedZimUri
}
