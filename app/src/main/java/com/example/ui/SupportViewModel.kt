package com.example.ui

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiSupportRepository
import com.example.data.BridgeConstants
import com.example.data.SupportTicket
import com.example.data.TicketMessage
import com.example.data.TicketRepository
import com.example.data.TicketStatus
import com.example.notifications.TicketNotificationHelper
import com.example.relay.TicketRelayJobService
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

data class AttachmentItem(
    val name: String,
    val uriString: String
)

data class ComposerDraft(
    val userGmail: String = "",
    val message: String = "",
    val imageAttachment: AttachmentItem? = null,
    val fileAttachment: AttachmentItem? = null,
    val isSubmitting: Boolean = false,
    val errorMessage: String? = null
)

data class ActionStatus(
    val isProcessing: Boolean = false,
    val streamingAiText: String = "",
    val errorMessage: String? = null,
    val infoMessage: String? = null
)

class SupportViewModel(
    private val repository: TicketRepository,
    private val aiRepository: AiSupportRepository,
    private val currentUserId: String,
    initialUserEmail: String
) : ViewModel() {

    private val _composerDraft = MutableStateFlow(
        ComposerDraft(userGmail = initialUserEmail)
    )
    val composerDraft: StateFlow<ComposerDraft> = _composerDraft.asStateFlow()

    private val _selectedTicketId = MutableStateFlow<String?>(null)
    val selectedTicketId: StateFlow<String?> = _selectedTicketId.asStateFlow()

    private val _actionStatus = MutableStateFlow(ActionStatus())
    val actionStatus: StateFlow<ActionStatus> = _actionStatus.asStateFlow()

    val ticketsState: StateFlow<UiState<List<SupportTicket>>> = repository.observeTickets(currentUserId)
        .map<List<SupportTicket>, UiState<List<SupportTicket>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing tickets", rootError)
            emit(UiState.Error(rootError.localizedMessage ?: "تعذّر تحميل التذاكر."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = UiState.Loading
        )

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val activeTicketState: StateFlow<UiState<SupportTicket?>> = _selectedTicketId
        .flatMapLatest { ticketId ->
            if (ticketId.isNullOrBlank()) {
                flowOf<UiState<SupportTicket?>>(UiState.Success(null))
            } else {
                repository.observeTicket(currentUserId, ticketId)
                    .map<SupportTicket?, UiState<SupportTicket?>> { UiState.Success(it) }
                    .catch { error ->
                        val firestoreError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (firestoreError == null && error is CancellationException) throw error
                        val rootError = firestoreError ?: error
                        Log.w(TAG, "Error observing active ticket", rootError)
                        emit(UiState.Error(rootError.localizedMessage ?: "تعذّر تحميل تفاصيل التذكرة."))
                    }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = UiState.Loading
        )

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val activeMessagesState: StateFlow<UiState<List<TicketMessage>>> = _selectedTicketId
        .flatMapLatest { ticketId ->
            if (ticketId.isNullOrBlank()) {
                flowOf<UiState<List<TicketMessage>>>(UiState.Success(emptyList()))
            } else {
                repository.observeMessages(currentUserId, ticketId)
                    .map<List<TicketMessage>, UiState<List<TicketMessage>>> { UiState.Success(it) }
                    .catch { error ->
                        val firestoreError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (firestoreError == null && error is CancellationException) throw error
                        val rootError = firestoreError ?: error
                        Log.w(TAG, "Error observing messages", rootError)
                        emit(UiState.Error(rootError.localizedMessage ?: "تعذّر تحميل المحادثة."))
                    }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = UiState.Loading
        )

    fun selectTicket(ticketId: String?) {
        _selectedTicketId.value = ticketId
        _actionStatus.value = ActionStatus()
    }

    fun updateGmail(gmail: String) {
        _composerDraft.value = _composerDraft.value.copy(userGmail = gmail, errorMessage = null)
    }

    fun updateMessage(message: String) {
        _composerDraft.value = _composerDraft.value.copy(message = message, errorMessage = null)
    }

    fun attachImage(context: Context, uri: Uri) {
        val name = resolveDisplayName(context, uri) ?: "صورة_مرفقة.jpg"
        _composerDraft.value = _composerDraft.value.copy(
            imageAttachment = AttachmentItem(name = name, uriString = uri.toString()),
            errorMessage = null
        )
    }

    fun removeImageAttachment() {
        _composerDraft.value = _composerDraft.value.copy(imageAttachment = null)
    }

    fun attachFile(context: Context, uri: Uri) {
        val name = resolveDisplayName(context, uri) ?: "ملف_مرفق"
        _composerDraft.value = _composerDraft.value.copy(
            fileAttachment = AttachmentItem(name = name, uriString = uri.toString()),
            errorMessage = null
        )
    }

    fun removeFileAttachment() {
        _composerDraft.value = _composerDraft.value.copy(fileAttachment = null)
    }

    fun clearActionMessages() {
        _actionStatus.value = _actionStatus.value.copy(errorMessage = null, infoMessage = null)
    }

    fun submitTicket(
        context: Context,
        onCreated: (String) -> Unit
    ) {
        val draft = _composerDraft.value
        val gmail = draft.userGmail.trim()
        val body = draft.message.trim()

        if (!gmail.contains("@") || !gmail.contains(".") || gmail.length < 5) {
            _composerDraft.value = draft.copy(errorMessage = "يرجى إدخال بريد Gmail صحيح لاستلام الردود.")
            return
        }
        if (body.isBlank()) {
            _composerDraft.value = draft.copy(errorMessage = "يرجى كتابة نص الرسالة قبل الإرسال.")
            return
        }

        viewModelScope.launch {
            _composerDraft.value = draft.copy(isSubmitting = true, errorMessage = null)
            val result = repository.createTicket(
                userGmail = gmail,
                message = body,
                attachmentImageName = draft.imageAttachment?.name,
                attachmentImageUri = draft.imageAttachment?.uriString,
                attachmentFileName = draft.fileAttachment?.name,
                attachmentFileUri = draft.fileAttachment?.uriString
            )
            result.onSuccess { ticketId ->
                TicketRelayJobService.schedulePeriodicRelay(context.applicationContext)
                _selectedTicketId.value = ticketId
                _composerDraft.value = ComposerDraft(userGmail = gmail)
                onCreated(ticketId)
            }.onFailure { err ->
                _composerDraft.value = _composerDraft.value.copy(
                    isSubmitting = false,
                    errorMessage = err.localizedMessage ?: "تعذّر إرسال الرسالة، حاول مجدداً."
                )
            }
        }
    }

    fun simulateDaysElapsed(ticket: SupportTicket, addDays: Long) {
        val status = ticket.parsedStatus()
        if (status != TicketStatus.WAITING_SHORT && status != TicketStatus.WAITING_YEARS) return

        viewModelScope.launch {
            _actionStatus.value = ActionStatus(isProcessing = true)
            val newOffset = (ticket.simulatedDaysOffset + addDays).coerceAtMost(36500L)
            val newTotalDays = ticket.totalElapsedDays() + addDays
            val newStatus = if (newTotalDays >= BridgeConstants.DAYS_FOR_YEARS_MESSAGE) {
                TicketStatus.WAITING_YEARS
            } else {
                TicketStatus.WAITING_SHORT
            }
            val newReminderCount = ticket.reminderCount + 1L
            val relayBody = "تنبيه تلقائي من (${BridgeConstants.BRAND_RELAY_EMAIL}) إلى (${BridgeConstants.DEVELOPER_OFFICIAL_EMAIL}): " +
                "مرّ $newTotalDays يوماً دون رد على طلب المستخدم (${ticket.userGmail}). يرجى الرد فوراً قبل الحظر التلقائي."

            val res = repository.progressWaitingAndReminders(
                ticketId = ticket.id,
                newStatus = newStatus,
                newSimulatedDaysOffset = newOffset,
                newReminderCount = newReminderCount,
                relayAlertBody = relayBody
            )
            res.onSuccess {
                _actionStatus.value = ActionStatus(
                    infoMessage = "تم تحديث مدة الانتظار وإرسال تذكير جديد للمطور عبر البريد الوسيط."
                )
            }.onFailure { err ->
                _actionStatus.value = ActionStatus(
                    errorMessage = err.localizedMessage ?: "فشل تحديث حالة الانتظار."
                )
            }
        }
    }

    fun sendBrandRelayReminder(ticket: SupportTicket) {
        val status = ticket.parsedStatus()
        if (status != TicketStatus.WAITING_SHORT && status != TicketStatus.WAITING_YEARS) return

        viewModelScope.launch {
            _actionStatus.value = ActionStatus(isProcessing = true)
            val nextCount = ticket.reminderCount + 1L
            val relayBody = "تذكير رقم #$nextCount من البريد الوسيط (${BridgeConstants.BRAND_RELAY_EMAIL}): " +
                "تم إرسال إشعار متابعة عاجل إلى (${BridgeConstants.DEVELOPER_OFFICIAL_EMAIL}) للرد على هذه التذكرة."
            val res = repository.progressWaitingAndReminders(
                ticketId = ticket.id,
                newStatus = status,
                newSimulatedDaysOffset = ticket.simulatedDaysOffset,
                newReminderCount = nextCount,
                relayAlertBody = relayBody
            )
            res.onSuccess {
                _actionStatus.value = ActionStatus(infoMessage = "تم إرسال رسالة تذكير جديدة للمطور.")
            }.onFailure { err ->
                _actionStatus.value = ActionStatus(
                    errorMessage = err.localizedMessage ?: "تعذّر إرسال التذكير."
                )
            }
        }
    }

    fun simulateDeveloperReply(
        context: Context,
        ticket: SupportTicket,
        customReply: String,
        onReplied: () -> Unit
    ) {
        val replyText = customReply.trim().ifBlank {
            "مرحباً، تم استلام رسالتك ومراجعتها من فريق التطوير (${BridgeConstants.DEVELOPER_OFFICIAL_EMAIL}). " +
                "نعمل حالياً على معالجة التفاصيل وسنتابع معك عبر بريدك (${ticket.userGmail})."
        }
        viewModelScope.launch {
            _actionStatus.value = ActionStatus(isProcessing = true)
            val res = repository.deliverDeveloperReply(
                ticketId = ticket.id,
                replyText = replyText,
                gmailCopyDispatched = true
            )
            res.onSuccess {
                TicketNotificationHelper.showDeveloperReplyNotification(
                    context = context.applicationContext,
                    ticketId = ticket.id,
                    replyPreview = replyText.take(90),
                    userGmail = ticket.userGmail
                )
                _actionStatus.value = ActionStatus(
                    infoMessage = "تم استلام رد المطور وإرسال إشعار فوري ونسخة لبريد Gmail."
                )
                onReplied()
            }.onFailure { err ->
                _actionStatus.value = ActionStatus(
                    errorMessage = err.localizedMessage ?: "تعذّر تسجيل رد المطور."
                )
            }
        }
    }

    fun triggerDeveloperBlockAndAiTakeover(
        context: Context,
        ticket: SupportTicket,
        onCompleted: () -> Unit
    ) {
        viewModelScope.launch {
            _actionStatus.value = ActionStatus(isProcessing = true, streamingAiText = "")
            val updatedDaysOffset = maxOf(
                ticket.simulatedDaysOffset,
                BridgeConstants.DAYS_FOR_AI_TAKEOVER
            )
            val totalDays = maxOf(ticket.totalElapsedDays(), BridgeConstants.DAYS_FOR_AI_TAKEOVER)

            val aiResult = aiRepository.generateEscalationReply(
                ticket = ticket,
                elapsedDays = totalDays,
                onPartialText = { partial ->
                    _actionStatus.value = _actionStatus.value.copy(
                        isProcessing = true,
                        streamingAiText = partial
                    )
                }
            )

            aiResult.onSuccess { aiReply ->
                val saveRes = repository.blockDeveloperAndDeliverAiReply(
                    ticketId = ticket.id,
                    newSimulatedDaysOffset = updatedDaysOffset,
                    newReminderCount = ticket.reminderCount + 1L,
                    aiReplyText = aiReply,
                    gmailCopyDispatched = true
                )
                saveRes.onSuccess {
                    TicketNotificationHelper.showAiTakeoverNotification(
                        context = context.applicationContext,
                        ticketId = ticket.id,
                        replyPreview = aiReply.take(90),
                        userGmail = ticket.userGmail
                    )
                    _actionStatus.value = ActionStatus(
                        infoMessage = "تم حظر المطور عن التذكرة وتولي الذكاء الاصطناعي الرد وإرسال إشعار فوري."
                    )
                    onCompleted()
                }.onFailure { err ->
                    _actionStatus.value = ActionStatus(
                        errorMessage = err.localizedMessage ?: "تعذّر حفظ رد الذكاء الاصطناعي."
                    )
                }
            }.onFailure { err ->
                _actionStatus.value = ActionStatus(
                    errorMessage = err.localizedMessage ?: "تعذّر توليد رد الذكاء الاصطناعي، يرجى المحاولة مرة أخرى."
                )
            }
        }
    }

    fun sendFollowUpMessage(ticket: SupportTicket, body: String) {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            _actionStatus.value = ActionStatus(isProcessing = true)
            val res = repository.appendUserFollowUpMessage(
                ticketId = ticket.id,
                userGmail = ticket.userGmail,
                body = trimmed
            )
            res.onSuccess {
                _actionStatus.value = ActionStatus()
            }.onFailure { err ->
                _actionStatus.value = ActionStatus(
                    errorMessage = err.localizedMessage ?: "تعذّر إرسال الرسالة."
                )
            }
        }
    }

    fun markGmailCopySent(ticketId: String) {
        viewModelScope.launch {
            repository.markGmailCopyDispatched(ticketId)
        }
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (cursor.moveToFirst() && nameIndex >= 0) {
                    cursor.getString(nameIndex)
                } else {
                    null
                }
            }
        }.getOrNull() ?: uri.lastPathSegment
    }

    private companion object {
        const val TAG = "SupportViewModel"
    }
}
