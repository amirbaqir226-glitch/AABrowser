package com.example.relay

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.example.data.BridgeConstants
import com.example.data.ReplySource
import com.example.data.SupportTicket

object GmailDispatcher {

    fun openTicketInGmailApp(context: Context, ticket: SupportTicket): Boolean {
        val uris = ArrayList<Uri>()
        ticket.attachmentImageUri?.let { runCatching { Uri.parse(it) }.getOrNull()?.let(uris::add) }
        ticket.attachmentFileUri?.let { runCatching { Uri.parse(it) }.getOrNull()?.let(uris::add) }

        val subject = "تذكرة تواصل مباشر مع المطور #${ticket.id.take(6)}"
        val body = buildString {
            appendLine("بريد المرسل (Gmail): ${ticket.userGmail}")
            appendLine("البريد الوسيط للمتابعة: ${ticket.brandRelayEmail}")
            appendLine("--------------------------------")
            appendLine(ticket.initialMessage)
        }

        val intent = if (uris.size > 1) {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "*/*"
                putExtra(Intent.EXTRA_EMAIL, arrayOf(BridgeConstants.DEVELOPER_OFFICIAL_EMAIL))
                putExtra(Intent.EXTRA_CC, arrayOf(ticket.brandRelayEmail))
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, body)
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = "*/*"
                putExtra(Intent.EXTRA_EMAIL, arrayOf(BridgeConstants.DEVELOPER_OFFICIAL_EMAIL))
                putExtra(Intent.EXTRA_CC, arrayOf(ticket.brandRelayEmail))
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, body)
                putExtra(Intent.EXTRA_STREAM, uris.first())
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            Intent(Intent.ACTION_SENDTO).apply {
                data = Uri.parse("mailto:${BridgeConstants.DEVELOPER_OFFICIAL_EMAIL}")
                putExtra(Intent.EXTRA_EMAIL, arrayOf(BridgeConstants.DEVELOPER_OFFICIAL_EMAIL))
                putExtra(Intent.EXTRA_CC, arrayOf(ticket.brandRelayEmail))
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, body)
            }
        }

        return launchGmailOrChooser(context, intent, "فتح الرسالة في Gmail")
    }

    fun openReplyCopyInGmailApp(context: Context, ticket: SupportTicket): Boolean {
        val sourceTitle = when (ticket.parsedReplySource()) {
            ReplySource.AI_ASSISTANT -> "رد الذكاء الاصطناعي (بعد حظر المطور)"
            ReplySource.DEVELOPER, null -> "رد المطور الرسمي"
        }
        val subject = "نسخة من $sourceTitle - تذكرة #${ticket.id.take(6)}"
        val body = buildString {
            appendLine("مرحباً ${ticket.userGmail}،")
            appendLine("هذه نسخة من الرد المستلم عبر تطبيق بريد المطور:")
            appendLine("--------------------------------")
            appendLine(ticket.replyText.orEmpty())
            appendLine("--------------------------------")
            appendLine("البريد الوسيط: ${ticket.brandRelayEmail}")
        }

        val intent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("mailto:${ticket.userGmail}")
            putExtra(Intent.EXTRA_EMAIL, arrayOf(ticket.userGmail))
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
        }
        return launchGmailOrChooser(context, intent, "نسخة الرد في تطبيق Gmail")
    }

    private fun launchGmailOrChooser(context: Context, intent: Intent, chooserTitle: String): Boolean {
        val pm = context.packageManager
        val gmailIntent = Intent(intent).apply { setPackage("com.google.android.gm") }
        return try {
            if (gmailIntent.resolveActivity(pm) != null) {
                context.startActivity(gmailIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            } else if (intent.resolveActivity(pm) != null) {
                context.startActivity(
                    Intent.createChooser(intent, chooserTitle)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                true
            } else {
                Toast.makeText(context, "لا يوجد تطبيق بريد مثبت على الجهاز.", Toast.LENGTH_SHORT).show()
                false
            }
        } catch (_: Exception) {
            Toast.makeText(context, "تعذّر فتح تطبيق Gmail.", Toast.LENGTH_SHORT).show()
            false
        }
    }
}
