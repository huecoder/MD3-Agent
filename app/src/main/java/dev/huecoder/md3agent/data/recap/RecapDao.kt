package dev.huecoder.md3agent.data.recap

import androidx.room.Dao
import androidx.room.Query
import dev.huecoder.md3agent.data.db.MessageRole
import dev.huecoder.md3agent.data.db.MessageStatus

data class RecapRow(
    val chatId: String,
    val agentId: String?,
    val providerId: String?,
    val fromSubagent: Boolean,
    val role: MessageRole,
    val status: MessageStatus,
    val createdAt: Long,
    val finishedAt: Long?,
    val modelId: String?,
    val promptTokens: Int?,
    val completionTokens: Int?,
    val callsTools: Boolean,
    val isBlank: Boolean,
)

data class RecapText(val chatId: String, val providerId: String?, val role: MessageRole, val createdAt: Long, val content: String)

@Dao
interface RecapDao {
    @Query(
        """
        SELECT COUNT(*) FROM messages m JOIN chats c ON c.id = m.chatId
        WHERE m.role = 'USER' AND c.parentChatId IS NULL AND m.createdAt >= :from AND m.createdAt < :to
        """,
    )
    suspend fun userMessages(from: Long, to: Long): Int

    @Query(
        """
        SELECT m.chatId, c.agentId, c.providerId, c.parentChatId IS NOT NULL AS fromSubagent, m.role, m.status, m.createdAt, m.finishedAt,
            m.modelId, m.promptTokens, m.completionTokens, m.toolCallsJson IS NOT NULL AS callsTools, TRIM(m.content) = '' AS isBlank
        FROM messages m JOIN chats c ON c.id = m.chatId
        WHERE m.role IN ('USER', 'ASSISTANT') AND m.createdAt >= :from AND m.createdAt < :to
        ORDER BY m.createdAt
        """,
    )
    suspend fun rows(from: Long, to: Long): List<RecapRow>

    @Query(
        """
        SELECT m.chatId, c.providerId, m.role, m.createdAt, SUBSTR(m.content, 1, :limit) AS content
        FROM messages m JOIN chats c ON c.id = m.chatId
        WHERE m.role IN ('USER', 'ASSISTANT') AND m.content != '' AND c.parentChatId IS NULL AND c.trashedAt IS NULL
            AND m.createdAt >= :from AND m.createdAt < :to
        ORDER BY m.createdAt DESC
        LIMIT :count
        """,
    )
    suspend fun texts(from: Long, to: Long, limit: Int, count: Int): List<RecapText>

    @Query(
        """
        SELECT COALESCE(SUM((LENGTH(toolCallsJson) - LENGTH(REPLACE(toolCallsJson, :marker, ''))) / LENGTH(:marker)), 0) FROM messages
        WHERE toolCallsJson IS NOT NULL AND createdAt >= :from AND createdAt < :to
        """,
    )
    suspend fun toolCalls(marker: String, from: Long, to: Long): Int

    @Query("SELECT COUNT(DISTINCT path) FROM file_revisions WHERE operation = 'CREATED' AND rolledBack = 0 AND createdAt >= :from AND createdAt < :to")
    suspend fun createdFiles(from: Long, to: Long): Int

    @Query("SELECT MIN(createdAt) FROM file_revisions")
    suspend fun firstRevisionAt(): Long?

    @Query("SELECT title FROM chats WHERE providerId = :providerId AND parentChatId IS NULL AND trashedAt IS NULL AND updatedAt >= :from AND createdAt < :to ORDER BY updatedAt DESC LIMIT :count")
    suspend fun titles(providerId: String, from: Long, to: Long, count: Int): List<String>
}
