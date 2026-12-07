package dev.huecoder.md3agent.data.chat

import dev.huecoder.md3agent.data.attachments.Attachment
import dev.huecoder.md3agent.data.attachments.AttachmentStore
import dev.huecoder.md3agent.data.db.ChatEntity
import dev.huecoder.md3agent.data.db.MessageEntity
import dev.huecoder.md3agent.data.db.MessageStatus
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@Serializable
data class ArchivedChat(val chat: ChatEntity, val messages: List<MessageEntity>)

@Serializable
private data class Manifest(val format: Int, val chats: List<ArchivedChat>)

object ChatArchive {
    private const val MANIFEST = "chats.json"
    private const val FILES = "files/"
    private const val FORMAT = 1
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    fun write(output: OutputStream, chats: List<ArchivedChat>, fileOf: (Attachment) -> File) {
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry(MANIFEST))
            zip.write(json.encodeToString(Manifest(FORMAT, chats)).toByteArray())
            zip.closeEntry()
            attachmentsOf(chats.flatMap { it.messages }).distinctBy { it.id }.forEach { attachment ->
                val file = fileOf(attachment).takeIf { it.exists() } ?: return@forEach
                zip.putNextEntry(ZipEntry(FILES + attachment.id))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    suspend fun read(input: InputStream, store: AttachmentStore): List<ArchivedChat> {
        val restored = HashMap<String, Attachment>()
        try {
            val zip = ZipInputStream(input)
            var manifest: Manifest? = null
            var wanted = emptyMap<String, Attachment>()
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.name == MANIFEST) {
                    manifest = json.decodeFromString<Manifest>(zip.readBytes().decodeToString())
                    wanted = attachmentsOf(manifest.chats.flatMap { it.messages }).associateBy { it.id }
                } else if (manifest != null && entry.name.startsWith(FILES)) {
                    val original = wanted[entry.name.removePrefix(FILES)] ?: continue
                    restored[original.id] = store.restore(original, zip)
                }
            }
            val parsed = manifest?.takeIf { it.format <= FORMAT } ?: throw IOException("Not a chat export")
            return parsed.chats.map { rebase(it, restored) }
        } catch (e: Exception) {
            store.delete(restored.values.toList())
            throw e
        }
    }

    internal fun rebase(
        archived: ArchivedChat,
        files: Map<String, Attachment>,
        newId: () -> String = { UUID.randomUUID().toString() },
    ): ArchivedChat {
        val chatId = newId()
        val ids = archived.messages.associate { it.id to newId() }
        val messages = archived.messages.map { message ->
            message.copy(
                id = ids.getValue(message.id),
                chatId = chatId,
                parentId = message.parentId?.let(ids::get),
                status = if (message.status == MessageStatus.STREAMING) MessageStatus.CANCELLED else message.status,
                attachmentsJson = Attachment.encode(Attachment.decode(message.attachmentsJson).mapNotNull { files[it.id] }),
            )
        }
        val chat = archived.chat.copy(
            id = chatId,
            providerId = null,
            modelId = null,
            reasoningEffort = null,
            folderId = null,
            archivedAt = null,
            trashedAt = null,
            leafId = archived.chat.leafId?.let(ids::get),
        )
        return ArchivedChat(chat, messages)
    }

    private fun attachmentsOf(messages: List<MessageEntity>) = messages.flatMap { Attachment.decode(it.attachmentsJson) }
}
