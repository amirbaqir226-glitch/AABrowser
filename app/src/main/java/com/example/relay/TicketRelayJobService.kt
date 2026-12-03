package com.example.relay

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.util.Log
import com.example.ai.AiSupportRepository
import com.example.data.BridgeConstants
import com.example.data.TicketRepository
import com.example.data.TicketStatus
import com.example.notifications.TicketNotificationHelper
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class TicketRelayJobService : JobService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartJob(params: JobParameters?): Boolean {
        val user = Firebase.auth.currentUser
        if (user == null) {
            jobFinished(params, false)
            return false
        }

        serviceScope.launch {
            try {
                val repo = TicketRepository(applicationContext)
                val aiRepo = AiSupportRepository()
                val waitingResult = repo.getWaitingTicketsOnce(user.uid)
                val waitingTickets = waitingResult.getOrDefault(emptyList())

                for (ticket in waitingTickets) {
                    val elapsedDays = ticket.totalElapsedDays()
                    when {
                        elapsedDays >= BridgeConstants.DAYS_FOR_AI_TAKEOVER -> {
                            val aiResult = aiRepo.generateEscalationReply(ticket, elapsedDays)
                            aiResult.onSuccess { replyText ->
                                repo.blockDeveloperAndDeliverAiReply(
                                    ticketId = ticket.id,
                                    newSimulatedDaysOffset = ticket.simulatedDaysOffset,
                                    newReminderCount = ticket.reminderCount + 1L,
                                    aiReplyText = replyText,
                                    gmailCopyDispatched = true
                                )
                                TicketNotificationHelper.showAiTakeoverNotification(
                                    context = applicationContext,
                                    ticketId = ticket.id,
                                    replyPreview = replyText.take(90),
                                    userGmail = ticket.userGmail
                                )
                            }
                        }

                        elapsedDays >= BridgeConstants.DAYS_FOR_YEARS_MESSAGE &&
                            ticket.parsedStatus() == TicketStatus.WAITING_SHORT -> {
                            repo.progressWaitingAndReminders(
                                ticketId = ticket.id,
                                newStatus = TicketStatus.WAITING_YEARS,
                                newSimulatedDaysOffset = ticket.simulatedDaysOffset,
                                newReminderCount = ticket.reminderCount + 1L,
                                relayAlertBody = "متابعة خلفية من (${BridgeConstants.BRAND_RELAY_EMAIL}): مرت أيام طويلة دون رد. تم إرسال تذكير عاجل للمطور (${BridgeConstants.DEVELOPER_OFFICIAL_EMAIL})."
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Background ticket relay check failed", e)
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        serviceScope.cancel()
        return true
    }

    companion object {
        private const val TAG = "TicketRelayJob"
        private const val JOB_ID = 7023

        fun schedulePeriodicRelay(context: Context) {
            val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
            val component = ComponentName(context, TicketRelayJobService::class.java)
            val jobInfo = JobInfo.Builder(JOB_ID, component)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(15L * 60L * 1000L)
                .setPersisted(false)
                .build()
            scheduler.schedule(jobInfo)
        }
    }
}
