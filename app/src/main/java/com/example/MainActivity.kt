package com.example

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.ai.AiSupportRepository
import com.example.ai.configureAppCheck
import com.example.auth.authStateFlow
import com.example.auth.signOut
import com.example.data.TicketRepository
import com.example.notifications.TicketNotificationHelper
import com.example.ui.SupportViewModel
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.ComposerScreen
import com.example.ui.screens.WaitingScreen
import com.example.ui.theme.DevBridgeTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

private const val ROUTE_COMPOSER = "composer"
private const val ROUTE_WAITING = "waiting/{ticketId}"
private const val ROUTE_CHAT = "chat/{ticketId}"

class MainActivity : ComponentActivity() {
    private val deepLinkTicketIdState = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent before any UI or Firebase operations
        configureAppCheck(this, intent)
        TicketNotificationHelper.ensureChannel(this)
        deepLinkTicketIdState.value = intent?.getStringExtra(TicketNotificationHelper.EXTRA_TICKET_ID)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )

        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                DevBridgeTheme {
                    AppRoot(
                        deepLinkTicketId = deepLinkTicketIdState.value,
                        onDeepLinkConsumed = { deepLinkTicketIdState.value = null }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val ticketId = intent.getStringExtra(TicketNotificationHelper.EXTRA_TICKET_ID)
        if (!ticketId.isNullOrBlank()) {
            deepLinkTicketIdState.value = ticketId
        }
    }
}

@Composable
private fun AppRoot(
    deepLinkTicketId: String?,
    onDeepLinkConsumed: () -> Unit
) {
    val context = LocalContext.current
    var hasNotificationPermission by remember {
        mutableStateOf(TicketNotificationHelper.hasNotificationPermission(context))
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotificationPermission = granted
    }

    // Request notification permission immediately upon opening the app for the first time
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !TicketNotificationHelper.hasNotificationPermission(context)
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val auth = Firebase.auth
    val currentUser by auth.authStateFlow()
        .collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser

    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        key(user.uid) {
            AuthenticatedAppContent(
                currentUser = user,
                hasNotificationPermission = hasNotificationPermission,
                onRequestNotificationPermission = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                },
                deepLinkTicketId = deepLinkTicketId,
                onDeepLinkConsumed = onDeepLinkConsumed
            )
        }
    }
}

@Composable
private fun AuthenticatedAppContent(
    currentUser: FirebaseUser,
    hasNotificationPermission: Boolean,
    onRequestNotificationPermission: () -> Unit,
    deepLinkTicketId: String?,
    onDeepLinkConsumed: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: SupportViewModel = viewModel(
        key = currentUser.uid,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                SupportViewModel(
                    repository = TicketRepository(db),
                    aiRepository = AiSupportRepository(),
                    currentUserId = currentUser.uid,
                    initialUserEmail = currentUser.email.orEmpty()
                )
            }
        }
    )

    val navController = rememberNavController()
    val draft by viewModel.composerDraft.collectAsStateWithLifecycle()
    val ticketsState by viewModel.ticketsState.collectAsStateWithLifecycle()
    val activeTicketState by viewModel.activeTicketState.collectAsStateWithLifecycle()
    val activeMessagesState by viewModel.activeMessagesState.collectAsStateWithLifecycle()
    val actionStatus by viewModel.actionStatus.collectAsStateWithLifecycle()

    LaunchedEffect(deepLinkTicketId) {
        if (!deepLinkTicketId.isNullOrBlank()) {
            viewModel.selectTicket(deepLinkTicketId)
            navController.navigate("chat/$deepLinkTicketId") {
                launchSingleTop = true
            }
            onDeepLinkConsumed()
        }
    }

    NavHost(
        navController = navController,
        startDestination = ROUTE_COMPOSER
    ) {
        composable(ROUTE_COMPOSER) {
            ComposerScreen(
                draft = draft,
                ticketsState = ticketsState,
                hasNotificationPermission = hasNotificationPermission,
                onRequestNotificationPermission = onRequestNotificationPermission,
                onGmailChange = viewModel::updateGmail,
                onMessageChange = viewModel::updateMessage,
                onImagePicked = { uri -> viewModel.attachImage(context, uri) },
                onRemoveImage = viewModel::removeImageAttachment,
                onFilePicked = { uri -> viewModel.attachFile(context, uri) },
                onRemoveFile = viewModel::removeFileAttachment,
                onSubmitTicket = {
                    viewModel.submitTicket(context) { ticketId ->
                        navController.navigate("waiting/$ticketId")
                    }
                },
                onOpenTicket = { ticket ->
                    viewModel.selectTicket(ticket.id)
                    when (ticket.parsedStatus()) {
                        com.example.data.TicketStatus.DEVELOPER_REPLIED,
                        com.example.data.TicketStatus.DEVELOPER_BLOCKED_AI_REPLIED -> {
                            navController.navigate("chat/${ticket.id}")
                        }
                        else -> {
                            navController.navigate("waiting/${ticket.id}")
                        }
                    }
                },
                onSignOut = {
                    signOut(credentialManager = credentialManager, scope = scope)
                }
            )
        }

        composable(
            route = ROUTE_WAITING,
            arguments = listOf(navArgument("ticketId") { type = NavType.StringType })
        ) { backStackEntry ->
            val ticketId = backStackEntry.arguments?.getString("ticketId")
            LaunchedEffect(ticketId) {
                viewModel.selectTicket(ticketId)
            }
            WaitingScreen(
                ticketState = activeTicketState,
                messagesState = activeMessagesState,
                actionStatus = actionStatus,
                onBack = { navController.popBackStack() },
                onOpenChat = { id ->
                    navController.navigate("chat/$id") {
                        launchSingleTop = true
                    }
                },
                onSimulateDays = { ticket, days ->
                    viewModel.simulateDaysElapsed(ticket, days)
                },
                onSendRelayReminder = { ticket ->
                    viewModel.sendBrandRelayReminder(ticket)
                },
                onSimulateDeveloperReply = { ticket, reply ->
                    viewModel.simulateDeveloperReply(context, ticket, reply) {
                        navController.navigate("chat/${ticket.id}") {
                            popUpTo("waiting/${ticket.id}") { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                },
                onTriggerBlockAndAi = { ticket ->
                    viewModel.triggerDeveloperBlockAndAiTakeover(context, ticket) {
                        navController.navigate("chat/${ticket.id}") {
                            popUpTo("waiting/${ticket.id}") { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                }
            )
        }

        composable(
            route = ROUTE_CHAT,
            arguments = listOf(navArgument("ticketId") { type = NavType.StringType })
        ) { backStackEntry ->
            val ticketId = backStackEntry.arguments?.getString("ticketId")
            LaunchedEffect(ticketId) {
                viewModel.selectTicket(ticketId)
            }
            ChatScreen(
                ticketState = activeTicketState,
                messagesState = activeMessagesState,
                onBack = { navController.popBackStack() },
                onSendFollowUp = { ticket, body ->
                    viewModel.sendFollowUpMessage(ticket, body)
                },
                onGmailCopyOpened = { id ->
                    viewModel.markGmailCopySent(id)
                }
            )
        }
    }
}
