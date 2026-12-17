package com.groundedwiki.app.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

@Serializable
data class SavedChat(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val createdAt: Long = System.currentTimeMillis(),
    val baseUrl: String = "",
    val archiveTitle: String = "",
    val messages: List<SavedMessage>,
)

@Serializable
data class SavedMessage(
    val role: String, // "user" | "assistant"
    val text: String,
    val answer: AskResponse? = null,
    val error: String? = null,
)

class ChatStore(context: Context) {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; prettyPrint = false }
    private val dir = File(context.filesDir, "saved_chats").apply { mkdirs() }
    private val file = File(dir, "chats.json")

    @Synchronized
    fun list(): List<SavedChat> {
        if (!file.exists()) return emptyList()
        return runCatching {
            json.decodeFromString<List<SavedChat>>(file.readText())
        }.getOrDefault(emptyList()).sortedByDescending { it.createdAt }
    }

    @Synchronized
    fun save(chat: SavedChat) {
        val current = list().filterNot { it.id == chat.id }.toMutableList()
        current.add(0, chat)
        file.writeText(json.encodeToString(current))
    }

    @Synchronized
    fun delete(id: String) {
        val remaining = list().filterNot { it.id == id }
        file.writeText(json.encodeToString(remaining))
    }

    @Synchronized
    fun get(id: String): SavedChat? = list().firstOrNull { it.id == id }
}
