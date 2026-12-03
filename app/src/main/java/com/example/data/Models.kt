package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

object BridgeConstants {
    const val DEVELOPER_OFFICIAL_EMAIL = "iraqicoders723@gmail.com"
    const val BRAND_RELAY_EMAIL = "relay@iraqicoders-bridge.com"
    const val DAYS_FOR_YEARS_MESSAGE = 7L
    const val DAYS_FOR_AI_TAKEOVER = 30L
}

enum class TicketStatus {
    WAITING_SHORT,
    WAITING_YEARS,
    DEVELOPER_REPLIED,
    DEVELOPER_BLOCKED_AI_REPLIED;

    companion object {
        fun safeValueOf(raw: String?): TicketStatus =
            entries.firstOrNull { it.name == raw } ?: WAITING_SHORT
    }
}

enum class SenderRole {
    USER,
    BRAND_RELAY,
    DEVELOPER,
    AI_ASSISTANT,
    SYSTEM;

    companion object {
        fun safeValueOf(raw: String?): SenderRole =
            entries.firstOrNull { it.name == raw } ?: SYSTEM
    }
}

enum class ReplySource {
    DEVELOPER,
    AI_ASSISTANT;

    companion object {
        fun safeValueOf(raw: String?): ReplySource? =
            entries.firstOrNull { it.name == raw }
    }
}

@Keep
@IgnoreExtraProperties
data class SupportTicket(
    @DocumentId val id: String = "",
    val userId: String = "",
    val userGmail: String = "",
    val developerEmail: String = BridgeConstants.DEVELOPER_OFFICIAL_EMAIL,
    val brandRelayEmail: String = BridgeConstants.BRAND_RELAY_EMAIL,
    val initialMessage: String = "",
    val attachmentImageName: String? = null,
    val attachmentImageUri: String? = null,
    val attachmentFileName: String? = null,
    val attachmentFileUri: String? = null,
    val status: String = TicketStatus.WAITING_SHORT.name,
    val simulatedDaysOffset: Long = 0L,
    val reminderCount: Long = 0L,
    val developerBlocked: Boolean = false,
    val replySource: String? = null,
    val replyText: String? = null,
    val gmailCopyDispatched: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun parsedStatus(): TicketStatus = TicketStatus.safeValueOf(status)

    fun parsedReplySource(): ReplySource? = ReplySource.safeValueOf(replySource)

    fun totalElapsedDays(nowMillis: Long = System.currentTimeMillis()): Long {
        val createdMillis = createdAt?.toDate()?.time ?: nowMillis
        val realDays = ((nowMillis - createdMillis).coerceAtLeast(0L)) / (24L * 60L * 60L * 1000L)
        return realDays + simulatedDaysOffset
    }
}

@Keep
@IgnoreExtraProperties
data class TicketMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val ticketId: String = "",
    val senderRole: String = SenderRole.USER.name,
    val senderLabel: String = "",
    val body: String = "",
    val attachmentImageName: String? = null,
    val attachmentImageUri: String? = null,
    val attachmentFileName: String? = null,
    val attachmentFileUri: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    fun parsedRole(): SenderRole = SenderRole.safeValueOf(senderRole)
}
