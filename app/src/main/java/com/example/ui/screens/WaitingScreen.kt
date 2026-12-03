package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.material.icons.rounded.MarkEmailRead
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Reply
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.BridgeConstants
import com.example.data.SupportTicket
import com.example.data.TicketMessage
import com.example.data.TicketStatus
import com.example.relay.GmailDispatcher
import com.example.ui.ActionStatus
import com.example.ui.UiState
import com.example.ui.theme.AmberSignal
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldPulse
import com.example.ui.theme.IndigoGlow
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianSurfaceHigh
import com.example.ui.theme.RoseAlert

@Composable
fun WaitingScreen(
    ticketState: UiState<SupportTicket?>,
    messagesState: UiState<List<TicketMessage>>,
    actionStatus: ActionStatus,
    onBack: () -> Unit,
    onOpenChat: (String) -> Unit,
    onSimulateDays: (SupportTicket, Long) -> Unit,
    onSendRelayReminder: (SupportTicket) -> Unit,
    onSimulateDeveloperReply: (SupportTicket, String) -> Unit,
    onTriggerBlockAndAi: (SupportTicket) -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    var showDevReplyDialog by remember { mutableStateOf(false) }
    var devReplyDraft by remember { mutableStateOf("") }

    val ticket = (ticketState as? UiState.Success)?.data
    val messages = (messagesState as? UiState.Success)?.data.orEmpty()

    // Automatically open chat if ticket transitions to replied/blocked while watching
    LaunchedEffect(ticket?.status) {
        val status = ticket?.parsedStatus()
        if (ticket != null && (status == TicketStatus.DEVELOPER_REPLIED || status == TicketStatus.DEVELOPER_BLOCKED_AI_REPLIED)) {
            onOpenChat(ticket.id)
        }
    }

    Scaffold(
        containerColor = ObsidianBg,
        topBar = {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onBack, modifier = Modifier.testTag("waiting_back_button")) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.back_action),
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Column {
                            Text(
                                text = "حالة التذكرة والمتابعة",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "عبر ${BridgeConstants.BRAND_RELAY_EMAIL}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (ticket != null) {
                        TextButton(
                            onClick = { onOpenChat(ticket.id) },
                            modifier = Modifier.testTag("open_chat_from_waiting_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Forum,
                                contentDescription = null,
                                tint = ElectricCyan,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("المحادثة", color = ElectricCyan)
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (ticketState) {
                is UiState.Loading -> {
                    CircularProgressIndicator(
                        color = ElectricCyan,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }

                is UiState.Error -> {
                    Text(
                        text = ticketState.message,
                        color = RoseAlert,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(24.dp)
                    )
                }

                is UiState.Success -> {
                    if (ticket == null) {
                        Text(
                            text = "لم يتم العثور على التذكرة.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    } else {
                        val elapsedDays = ticket.totalElapsedDays()
                        val isLongDelay = ticket.parsedStatus() == TicketStatus.WAITING_YEARS ||
                            elapsedDays >= BridgeConstants.DAYS_FOR_YEARS_MESSAGE
                        val accentColor = if (isLongDelay) AmberSignal else ElectricCyan
                        val waitingHeadline = if (isLongDelay) {
                            stringResource(R.string.waiting_years_text)
                        } else {
                            stringResource(R.string.waiting_short_text)
                        }

                        val pulseTransition = rememberInfiniteTransition(label = "waiting_pulse")
                        val pulseScale by pulseTransition.animateFloat(
                            initialValue = 0.92f,
                            targetValue = 1.18f,
                            animationSpec = infiniteRepeatable(
                                animation = tween(1600),
                                repeatMode = RepeatMode.Reverse
                            ),
                            label = "pulse_scale"
                        )
                        val pulseAlpha by pulseTransition.animateFloat(
                            initialValue = 0.45f,
                            targetValue = 0.10f,
                            animationSpec = infiniteRepeatable(
                                animation = tween(1600),
                                repeatMode = RepeatMode.Reverse
                            ),
                            label = "pulse_alpha"
                        )

                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = 600.dp)
                                .align(Alignment.TopCenter)
                                .verticalScroll(rememberScrollState())
                                .navigationBarsPadding()
                                .padding(horizontal = 20.dp, vertical = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            // Pulsing Waiting Hero Card
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                shape = RoundedCornerShape(26.dp),
                                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.4f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.size(116.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(104.dp)
                                                .scale(pulseScale)
                                                .alpha(pulseAlpha)
                                                .clip(CircleShape)
                                                .background(accentColor)
                                        )
                                        Box(
                                            modifier = Modifier
                                                .size(74.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    Brush.radialGradient(
                                                        listOf(
                                                            accentColor.copy(alpha = 0.35f),
                                                            ObsidianSurfaceHigh
                                                        )
                                                    )
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = if (isLongDelay) Icons.Rounded.Schedule else Icons.Rounded.HourglassBottom,
                                                contentDescription = waitingHeadline,
                                                tint = accentColor,
                                                modifier = Modifier.size(34.dp)
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(14.dp))

                                    AnimatedContent(
                                        targetState = waitingHeadline,
                                        label = "waiting_headline_transition"
                                    ) { text ->
                                        Text(
                                            text = text,
                                            style = MaterialTheme.typography.displaySmall,
                                            color = accentColor,
                                            fontWeight = FontWeight.Bold,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.testTag("waiting_status_text")
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(8.dp))

                                    Text(
                                        text = if (isLongDelay) {
                                            "مرت أيام طويلة ($elapsedDays يوماً) دون استجابة من المطور (${ticket.developerEmail}). يقوم بريد العلامة التجارية بتصعيد التنبيهات."
                                        } else {
                                            "تم إرسال رسالتك والمرفقات إلى المطور الرسمي (${ticket.developerEmail}). سيصلك إشعار فوري عند الرد."
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }

                            // Brand Relay Intermediary Telemetry Card
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                shape = RoundedCornerShape(20.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Rounded.MarkEmailRead,
                                            contentDescription = null,
                                            tint = IndigoGlow,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "نظام المتابعة عبر بريد العلامة التجارية",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        MetricPill(label = "أيام الانتظار", value = "$elapsedDays يوم", color = accentColor)
                                        MetricPill(label = "تنبيهات للمطور", value = "${ticket.reminderCount}", color = IndigoGlow)
                                        MetricPill(
                                            label = "بريدك",
                                            value = ticket.userGmail.substringBefore("@"),
                                            color = ElectricCyan
                                        )
                                    }

                                    val lastRelayMsg = messages.lastOrNull()
                                    if (lastRelayMsg != null) {
                                        Surface(
                                            color = ObsidianSurfaceHigh,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = lastRelayMsg.body,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(10.dp)
                                            )
                                        }
                                    }

                                    OutlinedButton(
                                        onClick = { GmailDispatcher.openTicketInGmailApp(context, ticket) },
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.45f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Email,
                                            contentDescription = null,
                                            tint = ElectricCyan,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "فتح وإرسال نسخة عبر تطبيق Gmail",
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }

                            // Streaming AI indicator if AI takeover is actively generating
                            if (actionStatus.isProcessing && actionStatus.streamingAiText.isNotBlank()) {
                                Card(
                                    colors = CardDefaults.cardColors(
                                        containerColor = IndigoGlow.copy(alpha = 0.14f)
                                    ),
                                    border = BorderStroke(1.dp, IndigoGlow.copy(alpha = 0.5f)),
                                    shape = RoundedCornerShape(18.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(14.dp)) {
                                        Text(
                                            text = "جاري صياغة الرد التلقائي بالذكاء الاصطناعي...",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = IndigoGlow
                                        )
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = actionStatus.streamingAiText,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }

                            if (!actionStatus.errorMessage.isNullOrBlank()) {
                                Card(
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.errorContainer
                                    ),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = actionStatus.errorMessage,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.padding(12.dp)
                                    )
                                }
                            }

                            // Clearly Labeled Time & Relay Simulation Controls
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = RoundedCornerShape(20.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = "لوحة محاكاة الزمن والوسيط (للاختبار الفوري)",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "اختبر تسلسل مرور الأيام الطويلة، تنبيهات البريد الوسيط، رد المطور، أو حظر المطور وتدخل الذكاء الاصطناعي فوراً:",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )

                                    OutlinedButton(
                                        onClick = { onSimulateDays(ticket, 10L) },
                                        enabled = !actionStatus.isProcessing,
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(1.dp, AmberSignal.copy(alpha = 0.6f)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("simulate_long_delay_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.FastForward,
                                            contentDescription = null,
                                            tint = AmberSignal,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "محاكاة مرور أيام طويلة ← (انتظر سنوات)",
                                            color = AmberSignal
                                        )
                                    }

                                    OutlinedButton(
                                        onClick = { onSendRelayReminder(ticket) },
                                        enabled = !actionStatus.isProcessing,
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(1.dp, IndigoGlow.copy(alpha = 0.5f)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("send_relay_reminder_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.NotificationsActive,
                                            contentDescription = null,
                                            tint = IndigoGlow,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "إرسال تذكير متابعة من بريد العلامة التجارية",
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }

                                    Button(
                                        onClick = { showDevReplyDialog = true },
                                        enabled = !actionStatus.isProcessing,
                                        shape = RoundedCornerShape(14.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = EmeraldPulse,
                                            contentColor = MaterialTheme.colorScheme.onPrimary
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("simulate_developer_reply_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Reply,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "محاكاة استجابة المطور + إشعار فوري",
                                            fontWeight = FontWeight.Bold
                                        )
                                    }

                                    Button(
                                        onClick = { onTriggerBlockAndAi(ticket) },
                                        enabled = !actionStatus.isProcessing,
                                        shape = RoundedCornerShape(14.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = RoseAlert,
                                            contentColor = MaterialTheme.colorScheme.onError
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("trigger_block_ai_button")
                                    ) {
                                        if (actionStatus.isProcessing) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(18.dp),
                                                color = MaterialTheme.colorScheme.onError,
                                                strokeWidth = 2.dp
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text("جاري حظر المطور وتشغيل الذكاء الاصطناعي...")
                                        } else {
                                            Icon(
                                                imageVector = Icons.Rounded.Block,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Icon(
                                                imageVector = Icons.Rounded.AutoAwesome,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = "تجاهل المطور ← حظر المطور وتدخل الذكاء الاصطناعي",
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (showDevReplyDialog) {
                            AlertDialog(
                                onDismissRequest = { showDevReplyDialog = false },
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                title = {
                                    Text(
                                        text = "استجابة المطور (${BridgeConstants.DEVELOPER_OFFICIAL_EMAIL})",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                },
                                text = {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            text = "أدخل نص رد المطور أو اتركه فارغاً لاستخدام رد تطويري جاهز:",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        OutlinedTextField(
                                            value = devReplyDraft,
                                            onValueChange = { devReplyDraft = it },
                                            placeholder = { Text("مرحباً، تم حل المشكلة في التحديث القادم...") },
                                            minLines = 3,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                },
                                confirmButton = {
                                    Button(
                                        onClick = {
                                            showDevReplyDialog = false
                                            onSimulateDeveloperReply(ticket, devReplyDraft)
                                            devReplyDraft = ""
                                        }
                                    ) {
                                        Text("إرسال الرد والإشعار")
                                    }
                                },
                                dismissButton = {
                                    TextButton(onClick = { showDevReplyDialog = false }) {
                                        Text("إلغاء")
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricPill(
    label: String,
    value: String,
    color: androidx.compose.ui.graphics.Color
) {
    Surface(
        color = color.copy(alpha = 0.12f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.3f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                color = color,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
