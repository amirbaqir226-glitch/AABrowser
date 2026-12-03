package com.example.ai

import android.util.Log
import com.example.data.BridgeConstants
import com.example.data.SupportTicket
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout

private const val TAG = "AiSupportRepo"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

class AiSupportRepository {
    private val systemPrompt = content {
        text(
            "أنت نظام الدعم الذكي الاحتياطي (AI Escalation Specialist) في تطبيق «بريد المطور». " +
                "عند تأخر المطور الرسمي (${BridgeConstants.DEVELOPER_OFFICIAL_EMAIL}) وتجاهله تنبيهات البريد الوسيط (${BridgeConstants.BRAND_RELAY_EMAIL})، " +
                "يتم حظر المطور من هذه التذكرة وتنتقل المسؤولية إليك تلقائياً. " +
                "مهمتك: صياغة رد واضح، عملي، ومباشر باللغة العربية (أو لغة المستخدم) يعالج طلب أو مشكلة المستخدم بدقة، " +
                "مع ذكر أنه تم تجاوز المطور المتأخر وإرسال نسخة من هذا الرد إلى بريد Gmail الخاص بالمستخدم."
        )
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = systemPrompt,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryModel by lazy {
        createModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun generateEscalationReply(
        ticket: SupportTicket,
        elapsedDays: Long,
        onPartialText: (String) -> Unit = {}
    ): Result<String> {
        val attachmentsSummary = buildList {
            ticket.attachmentImageName?.let { add("صورة مرفقة: $it") }
            ticket.attachmentFileName?.let { add("ملف مرفق: $it") }
        }.joinToString(" | ").ifBlank { "لا توجد مرفقات" }

        val prompt = """
            بريد المستخدم (Gmail): ${ticket.userGmail}
            عدد أيام الانتظار دون رد من المطور: $elapsedDays يوماً
            عدد تنبيهات التذكير المرسلة من البريد الوسيط (${ticket.brandRelayEmail}): ${ticket.reminderCount}
            المرفقات: $attachmentsSummary
            رسالة المستخدم الأصلية:
            "${ticket.initialMessage}"

            اكتب رداً متكاملاً ومساعداً للمستخدم يتضمن:
            1. إشعاراً واضحاً بتطبيق حظر/تجاوز للمطور (${ticket.developerEmail}) عن هذه التذكرة لتأخره.
            2. حلاً عملياً ومباشراً أو خطوات واضحة تعالج رسالة المستخدم.
            3. تأكيداً بأن نسخة من هذا الرد موجهة لبريده (${ticket.userGmail}).
        """.trimIndent()

        return try {
            val fullText = runWithFallback { model ->
                val accumulated = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        accumulated.append(delta)
                        onPartialText(accumulated.toString())
                    }
                }
                accumulated.toString()
            }
            if (fullText.isNotBlank()) {
                Result.success(fullText.trim())
            } else {
                Result.failure(IllegalStateException("أعاد نموذج الذكاء الاصطناعي استجابة فارغة."))
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI escalation generation timed out", e)
            Result.failure(e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI escalation generation failed", e)
            Result.failure(e)
        }
    }
}
