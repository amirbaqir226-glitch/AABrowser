package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.Firebase
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class TicketRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun observeTickets(userId: String): Flow<List<SupportTicket>> = flow {
        if (userId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/tickets"
        emitAll(
            db.collection("users").document(userId).collection("tickets")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        SupportTicket::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeTicket(userId: String, ticketId: String): Flow<SupportTicket?> = flow {
        if (userId.isBlank() || ticketId.isBlank()) {
            emit(null)
            return@flow
        }
        val path = "users/$userId/tickets/$ticketId"
        emitAll(
            db.collection("users").document(userId)
                .collection("tickets").document(ticketId)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            SupportTicket::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else {
                        null
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeMessages(userId: String, ticketId: String): Flow<List<TicketMessage>> = flow {
        if (userId.isBlank() || ticketId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/tickets/$ticketId/messages"
        emitAll(
            db.collection("users").document(userId)
                .collection("tickets").document(ticketId)
                .collection("messages")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        TicketMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun getWaitingTicketsOnce(userId: String): Result<List<SupportTicket>> {
        val path = "users/$userId/tickets"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val snapshot = db.collection("users").document(uid).collection("tickets")
                .get()
                .await()
            val waiting = snapshot.toObjects(
                SupportTicket::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ).filter {
                val st = it.parsedStatus()
                st == TicketStatus.WAITING_SHORT || st == TicketStatus.WAITING_YEARS
            }
            Result.success(waiting)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun createTicket(
        userGmail: String,
        message: String,
        attachmentImageName: String?,
        attachmentImageUri: String?,
        attachmentFileName: String?,
        attachmentFileUri: String?
    ): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/tickets"
        return try {
            val uid = requireUserId()
            val trimmedGmail = userGmail.trim()
            val trimmedMessage = message.trim()
            require(trimmedGmail.length in 5..160) { "البريد الإلكتروني غير صالح." }
            require(trimmedMessage.length in 1..4000) { "نص الرسالة مطلوب (1 إلى 4000 حرف)." }

            val ticketRef = db.collection("users").document(uid).collection("tickets").document()
            val ticketId = ticketRef.id
            docPath = ticketRef.path

            val rawTicketPayload = mapOf(
                "userId" to uid,
                "userGmail" to trimmedGmail,
                "developerEmail" to BridgeConstants.DEVELOPER_OFFICIAL_EMAIL,
                "brandRelayEmail" to BridgeConstants.BRAND_RELAY_EMAIL,
                "initialMessage" to trimmedMessage,
                "attachmentImageName" to attachmentImageName?.take(200)?.takeIf { it.isNotBlank() },
                "attachmentImageUri" to attachmentImageUri?.take(1000)?.takeIf { it.isNotBlank() },
                "attachmentFileName" to attachmentFileName?.take(200)?.takeIf { it.isNotBlank() },
                "attachmentFileUri" to attachmentFileUri?.take(1000)?.takeIf { it.isNotBlank() },
                "status" to TicketStatus.WAITING_SHORT.name,
                "simulatedDaysOffset" to 0L,
                "reminderCount" to 1L,
                "developerBlocked" to false,
                "gmailCopyDispatched" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            @Suppress("UNCHECKED_CAST")
            val ticketPayload = rawTicketPayload.filterValues { it != null } as Map<String, Any>

            val messagesCol = ticketRef.collection("messages")
            val userMsgRef = messagesCol.document()
            val relayMsgRef = messagesCol.document()

            val rawUserMsg = mapOf(
                "userId" to uid,
                "ticketId" to ticketId,
                "senderRole" to SenderRole.USER.name,
                "senderLabel" to trimmedGmail,
                "body" to trimmedMessage,
                "attachmentImageName" to attachmentImageName?.take(200)?.takeIf { it.isNotBlank() },
                "attachmentImageUri" to attachmentImageUri?.take(1000)?.takeIf { it.isNotBlank() },
                "attachmentFileName" to attachmentFileName?.take(200)?.takeIf { it.isNotBlank() },
                "attachmentFileUri" to attachmentFileUri?.take(1000)?.takeIf { it.isNotBlank() },
                "createdAt" to FieldValue.serverTimestamp()
            )
            @Suppress("UNCHECKED_CAST")
            val userMsgPayload = rawUserMsg.filterValues { it != null } as Map<String, Any>

            val relayMsgPayload = mapOf<String, Any>(
                "userId" to uid,
                "ticketId" to ticketId,
                "senderRole" to SenderRole.BRAND_RELAY.name,
                "senderLabel" to BridgeConstants.BRAND_RELAY_EMAIL,
                "body" to "تم استلام التذكرة وتوجيهها مع المرفقات إلى بريد المطور الرسمي (${BridgeConstants.DEVELOPER_OFFICIAL_EMAIL})، وجارٍ تفعيل المتابعة التلقائية.",
                "createdAt" to FieldValue.serverTimestamp()
            )

            // Write parent ticket first so exists() in messages rules passes reliably, then messages.
            ticketRef.set(ticketPayload).await()
            userMsgRef.set(userMsgPayload).await()
            relayMsgRef.set(relayMsgPayload).await()

            Result.success(ticketId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun progressWaitingAndReminders(
        ticketId: String,
        newStatus: TicketStatus,
        newSimulatedDaysOffset: Long,
        newReminderCount: Long,
        relayAlertBody: String? = null
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/tickets/$ticketId"
        return try {
            val uid = requireUserId()
            require(ticketId.isNotBlank()) { "Ticket ID must not be blank" }
            require(newStatus == TicketStatus.WAITING_SHORT || newStatus == TicketStatus.WAITING_YEARS)
            val ticketRef = db.collection("users").document(uid).collection("tickets").document(ticketId)
            docPath = ticketRef.path

            ticketRef.update(
                mapOf(
                    "status" to newStatus.name,
                    "simulatedDaysOffset" to newSimulatedDaysOffset.coerceIn(0L, 36500L),
                    "reminderCount" to newReminderCount.coerceIn(0L, 1000L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            if (!relayAlertBody.isNullOrBlank()) {
                val msgRef = ticketRef.collection("messages").document()
                msgRef.set(
                    mapOf(
                        "userId" to uid,
                        "ticketId" to ticketId,
                        "senderRole" to SenderRole.BRAND_RELAY.name,
                        "senderLabel" to BridgeConstants.BRAND_RELAY_EMAIL,
                        "body" to relayAlertBody.take(8000),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deliverDeveloperReply(
        ticketId: String,
        replyText: String,
        gmailCopyDispatched: Boolean = true
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/tickets/$ticketId"
        return try {
            val uid = requireUserId()
            val trimmedReply = replyText.trim().take(8000)
            require(ticketId.isNotBlank() && trimmedReply.isNotEmpty())
            val ticketRef = db.collection("users").document(uid).collection("tickets").document(ticketId)
            docPath = ticketRef.path

            ticketRef.update(
                mapOf(
                    "status" to TicketStatus.DEVELOPER_REPLIED.name,
                    "replySource" to ReplySource.DEVELOPER.name,
                    "replyText" to trimmedReply,
                    "gmailCopyDispatched" to gmailCopyDispatched,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            ticketRef.collection("messages").document().set(
                mapOf(
                    "userId" to uid,
                    "ticketId" to ticketId,
                    "senderRole" to SenderRole.DEVELOPER.name,
                    "senderLabel" to BridgeConstants.DEVELOPER_OFFICIAL_EMAIL,
                    "body" to trimmedReply,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun blockDeveloperAndDeliverAiReply(
        ticketId: String,
        newSimulatedDaysOffset: Long,
        newReminderCount: Long,
        aiReplyText: String,
        gmailCopyDispatched: Boolean = true
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/tickets/$ticketId"
        return try {
            val uid = requireUserId()
            val trimmedReply = aiReplyText.trim().take(8000)
            require(ticketId.isNotBlank() && trimmedReply.isNotEmpty())
            val ticketRef = db.collection("users").document(uid).collection("tickets").document(ticketId)
            docPath = ticketRef.path

            ticketRef.update(
                mapOf(
                    "status" to TicketStatus.DEVELOPER_BLOCKED_AI_REPLIED.name,
                    "simulatedDaysOffset" to newSimulatedDaysOffset.coerceIn(0L, 36500L),
                    "reminderCount" to newReminderCount.coerceIn(0L, 1000L),
                    "developerBlocked" to true,
                    "replySource" to ReplySource.AI_ASSISTANT.name,
                    "replyText" to trimmedReply,
                    "gmailCopyDispatched" to gmailCopyDispatched,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            ticketRef.collection("messages").document().set(
                mapOf(
                    "userId" to uid,
                    "ticketId" to ticketId,
                    "senderRole" to SenderRole.SYSTEM.name,
                    "senderLabel" to BridgeConstants.BRAND_RELAY_EMAIL,
                    "body" to "تم تطبيق حظر (Block) وتجاوز للمطور (${BridgeConstants.DEVELOPER_OFFICIAL_EMAIL}) عن هذه التذكرة لتأخره الشديد وتجاهله التنبيهات المتكررة. يتولى الذكاء الاصطناعي المهمة الآن.",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()

            ticketRef.collection("messages").document().set(
                mapOf(
                    "userId" to uid,
                    "ticketId" to ticketId,
                    "senderRole" to SenderRole.AI_ASSISTANT.name,
                    "senderLabel" to "المساعد الذكي (AI Escalation)",
                    "body" to trimmedReply,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun appendUserFollowUpMessage(
        ticketId: String,
        userGmail: String,
        body: String
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/tickets/$ticketId/messages"
        return try {
            val uid = requireUserId()
            val trimmed = body.trim().take(8000)
            require(ticketId.isNotBlank() && trimmed.isNotEmpty())
            val msgRef = db.collection("users").document(uid)
                .collection("tickets").document(ticketId)
                .collection("messages").document()
            docPath = msgRef.path
            msgRef.set(
                mapOf(
                    "userId" to uid,
                    "ticketId" to ticketId,
                    "senderRole" to SenderRole.USER.name,
                    "senderLabel" to userGmail.trim().ifBlank { "أنت" },
                    "body" to trimmed,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun markGmailCopyDispatched(ticketId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/tickets/$ticketId"
        return try {
            val uid = requireUserId()
            val ticketRef = db.collection("users").document(uid).collection("tickets").document(ticketId)
            docPath = ticketRef.path
            ticketRef.update(
                mapOf(
                    "gmailCopyDispatched" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }
}
