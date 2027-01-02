package tmapp

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import org.jetbrains.compose.resources.painterResource
import tmapp.generated.resources.Res
import tmapp.generated.resources.tmapp_app_icon
import java.util.prefs.Preferences
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import tmapp.environment.EnvironmentModule

/** Register additional task tabs here as the workspace grows. */
interface TaskTab {
    val title: String
    @Composable fun Content()
}

private data class AppliedTaskReminder(
    val company: String,
    val jobTitle: String,
    val task: String,
    val dueStart: LocalDate,
    val dueEnd: LocalDate
)

internal class BroadStatusTab @Inject constructor(
    private val notifications: BroadStatusNotifications,
    private val service: JobSearchService
) : TaskTab {
    override val title = "Broad Status"
    private val initialNotifications = notifications.initialState
    private var appliedListings by mutableStateOf<List<AppliedListing>?>(null)
    private var loadError by mutableStateOf(false)
    private var gmailAccounts by mutableStateOf(initialNotifications.gmailAccounts)
    private var gmailConnected by mutableStateOf(initialNotifications.gmailConnected)
    private var gmailBusy by mutableStateOf(false)
    private var gmailMessage by mutableStateOf<String?>(null)
    private var emailScanComplete by mutableStateOf(initialNotifications.emailScanComplete)
    private var emailResponses by mutableStateOf(initialNotifications.emailResponses)
    private var savedReplyCount by mutableIntStateOf(initialNotifications.savedReplyCount)
    private var lastReplyCheckAt by mutableStateOf(initialNotifications.lastReplyCheckAt)
    private var roverBusy by mutableStateOf(false)
    private var roverUnreadCount by mutableStateOf(initialNotifications.roverUnreadCount)
    private var roverCheckError by mutableStateOf<String?>(null)
    private var lastRoverCheckAt by mutableStateOf(initialNotifications.lastRoverCheckAt)

    @Composable
    override fun Content() {
        var refreshKey by remember { mutableIntStateOf(0) }
        val scope = rememberCoroutineScope()
        LaunchedEffect(refreshKey) {
            loadError = false
            runCatching { withContext(Dispatchers.IO) { service.loadAppliedListings() } }
                .onSuccess { appliedListings = it }
                .onFailure { loadError = true }
        }

        val today = LocalDate.now()
        val reminders = remember(appliedListings, today) {
            appliedListings.orEmpty().flatMap { listing ->
                val appliedDate = java.time.Instant.ofEpochMilli(listing.appliedAt)
                    .atZone(java.time.ZoneId.systemDefault()).toLocalDate()
                buildList {
                    if (!listing.reachedOut && !listing.reachedOutSkipped) add(AppliedTaskReminder(
                        listing.job.company, listing.job.title, "Reached out to recruiter", appliedDate, appliedDate
                    ))
                    if (!listing.followUpComplete && !listing.followUpSkipped) add(AppliedTaskReminder(
                        listing.job.company, listing.job.title, "Follow-up",
                        appliedDate.plusDays(6), appliedDate.plusDays(8)
                    ))
                }
            }.sortedBy { it.dueStart }
        }
        val dueNow = reminders.filter { !today.isBefore(it.dueStart) && !today.isAfter(it.dueEnd) }
        val overdue = reminders.filter { today.isAfter(it.dueEnd) }
        val upcoming = reminders.filter { today.isBefore(it.dueStart) }

        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text("Broad Status", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = { refreshKey++ }) { Text("Refresh") }
            }
            BroadStatusCard("Gmail responses", verticalSpacing = 12.dp) {
                val responseSummary = when {
                    gmailBusy -> "Checking for responses…"
                    savedReplyCount >= 0 -> responseCountLabel(savedReplyCount)
                    savedReplyCount == FAILED_REPLY_CHECK -> "Couldn't check for responses."
                    else -> "Waiting for the first automatic check."
                }
                val connectGmail: () -> Unit = {
                    gmailBusy = true
                    gmailMessage = "Waiting for Google sign-in…"
                    scope.launch {
                        try {
                            val connectedAccount = withContext(Dispatchers.IO) { notifications.connectGmail() }
                            gmailAccounts = notifications.gmailAccounts
                            gmailConnected = gmailAccounts.isNotEmpty()
                            savedReplyCount = UNKNOWN_REPLY_COUNT
                            notifications.saveReplyCheck(lastReplyCheckAt ?: 0L, UNKNOWN_REPLY_COUNT)
                            emailScanComplete = false
                            emailResponses = emptyList()
                            gmailMessage = "$connectedAccount connected with read-only access."
                        } catch (e: Exception) {
                            gmailMessage = e.message ?: "Gmail connection failed."
                        } finally {
                            gmailBusy = false
                        }
                    }
                }
                val disconnectGmail: (String) -> Unit = { accountEmail ->
                    notifications.disconnectGmail(accountEmail)
                    gmailAccounts = notifications.gmailAccounts
                    gmailConnected = gmailAccounts.isNotEmpty()
                    savedReplyCount = UNKNOWN_REPLY_COUNT
                    notifications.saveReplyCheck(lastReplyCheckAt ?: 0L, UNKNOWN_REPLY_COUNT)
                    emailScanComplete = false
                    emailResponses = emptyList()
                    if (!gmailConnected) {
                        gmailMessage = "All Gmail accounts disconnected."
                    } else {
                        gmailMessage = "$accountEmail disconnected."
                    }
                }
                val lastCheckText = lastReplyCheckAt?.let {
                    java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault())
                        .format(java.time.format.DateTimeFormatter.ofPattern("MMM d, yyyy h:mm a"))
                } ?: "Never"
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val controlsBesideText = maxWidth >= 820.dp
                    if (controlsBesideText) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.Top) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(responseSummary, color = MaterialTheme.colorScheme.onSurface)
                                if (!gmailConnected) {
                                    Text(
                                        "Set up the Gmail API and a Desktop app OAuth client in Google Cloud. Put TMAPP_GMAIL_CLIENT_ID and TMAPP_GMAIL_CLIENT_SECRET in gmail-client-secret.env in the TMApp folder, then restart TMApp.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                GmailConnectedAccountRows(gmailAccounts, gmailBusy, disconnectGmail)
                                gmailMessage?.let {
                                    Text(it, style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Spacer(Modifier.width(16.dp))
                            Column(horizontalAlignment = androidx.compose.ui.Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (gmailConnected) LastReplyCheckLabel(lastCheckText)
                                DisableSelection { Button(
                                    enabled = !gmailBusy && initialNotifications.hasGmailClientId,
                                    onClick = connectGmail
                                ) { Text(if (gmailBusy) "Waiting for Google…" else if (gmailConnected) "Add Gmail account" else "Connect Gmail") } }
                            }
                        }
                    } else {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(responseSummary, color = MaterialTheme.colorScheme.onSurface)
                            if (!gmailConnected) {
                                Text(
                                    "Set up the Gmail API and a Desktop app OAuth client in Google Cloud. Put TMAPP_GMAIL_CLIENT_ID and TMAPP_GMAIL_CLIENT_SECRET in gmail-client-secret.env in the TMApp folder, then restart TMApp.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            GmailConnectedAccountRows(gmailAccounts, gmailBusy, disconnectGmail)
                            gmailMessage?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                if (gmailConnected) {
                                    Column(horizontalAlignment = androidx.compose.ui.Alignment.End,
                                        verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        LastReplyCheckLabel(lastCheckText)
                                    }
                                }
                                DisableSelection { Button(
                                    enabled = !gmailBusy && initialNotifications.hasGmailClientId,
                                    onClick = connectGmail
                                ) { Text(if (gmailBusy) "Waiting for Google…" else if (gmailConnected) "Add Gmail account" else "Connect Gmail") } }
                            }
                        }
                    }
                }
                    if (emailScanComplete) {
                        if (emailResponses.isNotEmpty()) {
                            Text("Possible job-related replies · verify each match", style = MaterialTheme.typography.titleSmall)
                            emailResponses.forEach { response ->
                                HorizontalDivider()
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text("${response.job.title} · ${response.job.company}", style = MaterialTheme.typography.labelLarge)
                                    Text("${response.subject} — ${response.sender} · ${response.accountEmail}", style = MaterialTheme.typography.bodyMedium)
                                    val received = java.time.Instant.ofEpochMilli(response.receivedAt)
                                        .atZone(java.time.ZoneId.systemDefault())
                                        .format(java.time.format.DateTimeFormatter.ofPattern("MMM d, yyyy h:mm a"))
                                    Text("$received · ${response.snippet}", style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    if (response.threadId.isBlank()) {
                                        Text("Open in Gmail",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    } else {
                                        DisableSelection { TextButton(onClick = {
                                            runCatching {
                                                java.awt.Desktop.getDesktop().browse(
                                                    java.net.URI.create(
                                                        "https://mail.google.com/mail/?authuser=${java.net.URLEncoder.encode(response.accountEmail, java.nio.charset.StandardCharsets.UTF_8)}#all/${response.threadId}"
                                                    )
                                                )
                                            }
                                        }) { Text("Open in Gmail") } }
                                    }
                                }
                            }
                        }
                    }
            }

            BroadStatusCard("Rover notifications") {
                val roverCheckedText = lastRoverCheckAt?.let { checkedAt ->
                    java.time.Instant.ofEpochMilli(checkedAt)
                        .atZone(java.time.ZoneId.systemDefault())
                        .format(java.time.format.DateTimeFormatter.ofPattern("MMM d, yyyy h:mm a"))
                } ?: "Never"
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val controlsBesideText = maxWidth >= 820.dp
                    if (controlsBesideText) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.Top) {
                            RoverNotificationSummary(
                                isBusy = roverBusy,
                                error = roverCheckError,
                                unreadCount = roverUnreadCount,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(16.dp))
                            RoverNotificationControls(
                                checkedText = roverCheckedText,
                                isBusy = roverBusy,
                                onCheck = { scope.launch { runRoverCheck() } }
                            )
                        }
                    } else {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            RoverNotificationSummary(
                                isBusy = roverBusy,
                                error = roverCheckError,
                                unreadCount = roverUnreadCount,
                                modifier = Modifier.fillMaxWidth()
                            )
                            RoverNotificationControls(
                                checkedText = roverCheckedText,
                                isBusy = roverBusy,
                                onCheck = { scope.launch { runRoverCheck() } }
                            )
                        }
                    }
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = androidx.compose.ui.Alignment.Top) {
                BroadStatusCard("Applied tasks", modifier = Modifier.weight(2f)) {
                    when {
                        loadError -> Text("Couldn't load the Applied task list.", color = MaterialTheme.colorScheme.error)
                        appliedListings == null -> Text("Checking Applied tasks…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        appliedListings.isNullOrEmpty() -> Text("No applied listings yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        dueNow.isNotEmpty() || overdue.isNotEmpty() -> {
                            Text("${dueNow.size + overdue.size} task${if (dueNow.size + overdue.size == 1) "" else "s"} need attention")
                            dueNow.forEach { AppliedReminderLine(it, "Due today", Color(0xFFFFD54F)) }
                            overdue.forEach {
                                val days = ChronoUnit.DAYS.between(it.dueEnd, today)
                                AppliedReminderLine(it, "$days day${if (days == 1L) "" else "s"} overdue", Color(0xFFEF5350))
                            }
                        }
                        upcoming.isNotEmpty() -> {
                            val nextDate = upcoming.first().dueStart
                            upcoming.filter { it.dueStart == nextDate }.forEach {
                                val days = ChronoUnit.DAYS.between(today, it.dueStart)
                                AppliedReminderLine(it, "In $days day${if (days == 1L) "" else "s"}", Color(0xFFB0B0B0))
                            }
                        }
                        else -> Text("Nothing to do in Applied right now.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                BroadStatusCard("Application Target (3-5)", modifier = Modifier.weight(1f)) {
                    val applicationsToday = appliedListings.orEmpty().count { listing ->
                        java.time.Instant.ofEpochMilli(listing.appliedAt)
                            .atZone(java.time.ZoneId.systemDefault()).toLocalDate() == today
                    }
                    val countColor = when {
                        loadError || appliedListings == null -> MaterialTheme.colorScheme.onSurfaceVariant
                        applicationsToday < 3 -> Color(0xFFE57373)
                        else -> Color(0xFF81C784)
                    }
                    Text(
                        if (loadError || appliedListings == null) "—" else applicationsToday.toString(),
                        modifier = Modifier.fillMaxWidth(),
                        style = MaterialTheme.typography.displayLarge,
                        color = countColor,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
        }
    }

    @Composable
    fun KeepReplyChecksRunning() {
        LaunchedEffect(this) {
            if (System.currentTimeMillis() - (lastRoverCheckAt ?: 0L) >= REPLY_CHECK_INTERVAL_MS) {
                runRoverCheck()
            }
            while (isActive) {
                gmailAccounts = notifications.gmailAccounts
                gmailConnected = gmailAccounts.isNotEmpty()
                val now = System.currentTimeMillis()
                if (gmailConnected && (savedReplyCount == UNKNOWN_REPLY_COUNT ||
                        now - (lastReplyCheckAt ?: 0L) >= REPLY_CHECK_INTERVAL_MS)) {
                    runReplyCheck()
                }
                delay(SCHEDULER_RECHECK_MS)
            }
        }
    }

    private suspend fun runReplyCheck() {
        if (gmailBusy || !notifications.gmailConnected) return
        gmailConnected = true
        gmailBusy = true
        val checkedAt = System.currentTimeMillis()
        gmailMessage = "Automatically checking Gmail for possible job replies…"
        try {
            val listings = withContext(Dispatchers.IO) { service.loadAppliedListings() }
            appliedListings = listings
            loadError = false
            val scan = withContext(Dispatchers.IO) { notifications.findReplies(listings) }
            emailResponses = scan.responses
            gmailAccounts = notifications.gmailAccounts
            gmailConnected = gmailAccounts.isNotEmpty()
            savedReplyCount = emailResponses.size
            emailScanComplete = true
            gmailMessage = scan.warnings.takeIf { it.isNotEmpty() }?.joinToString("\n")
        } catch (e: Exception) {
            savedReplyCount = FAILED_REPLY_CHECK
            gmailMessage = e.message ?: "Automatic Gmail scan failed."
        } finally {
            lastReplyCheckAt = checkedAt
            notifications.saveReplyCheck(checkedAt, savedReplyCount)
            gmailBusy = false
        }
    }

    private suspend fun runRoverCheck() {
        if (roverBusy) return
        roverBusy = true
        roverCheckError = null
        var unreadCount: Int? = null
        try {
            unreadCount = withContext(Dispatchers.IO) { notifications.checkRoverNotifications() }
            roverUnreadCount = unreadCount
        } catch (e: Exception) {
            roverCheckError = e.message ?: "Couldn't check Rover notifications."
        } finally {
            val checkedAt = System.currentTimeMillis()
            lastRoverCheckAt = checkedAt
            notifications.saveRoverCheck(checkedAt, unreadCount)
            roverBusy = false
        }
    }

    private companion object {
        const val REPLY_CHECK_INTERVAL_MS = 3 * 60 * 60 * 1000L
        const val SCHEDULER_RECHECK_MS = 15 * 1000L
    }
}

private fun responseCountLabel(count: Int): String = when (count) {
    0 -> "No responses"
    1 -> "1 response"
    else -> "$count responses"
}

@Composable
private fun GmailConnectedAccountRows(
    accounts: List<String>,
    isBusy: Boolean,
    onDisconnect: (String) -> Unit
) {
    accounts.forEach { accountEmail ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            SelectionContainer(Modifier.weight(1f)) {
                Text(accountEmail, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            DisableSelection {
                TextButton(onClick = { onDisconnect(accountEmail) }, enabled = !isBusy) { Text("Disconnect") }
            }
        }
    }
}

@Composable
private fun RoverNotificationSummary(
    isBusy: Boolean,
    error: String?,
    unreadCount: Int?,
    modifier: Modifier
) {
    val summary = when {
        isBusy -> "Checking Rover notifications…"
        error != null -> error
        unreadCount == null -> "Rover notifications haven't been checked yet."
        unreadCount == 0 -> "No notifications"
        else -> "$unreadCount unread Rover notification${if (unreadCount == 1) "" else "s"}."
    }
    Text(
        summary,
        modifier = modifier,
        color = if (error == null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun RoverNotificationControls(
    checkedText: String,
    isBusy: Boolean,
    onCheck: () -> Unit
) {
    Column(
        horizontalAlignment = androidx.compose.ui.Alignment.End,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        LastReplyCheckLabel(checkedText)
        DisableSelection {
            FilledTonalButton(onClick = onCheck, enabled = !isBusy) {
                Text(if (isBusy) "Checking…" else "Check Rover")
            }
        }
    }
}

@Composable
private fun LastReplyCheckLabel(lastCheckText: String) {
    Text(
        "Last checked: $lastCheckText",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun AppliedReminderLine(reminder: AppliedTaskReminder, timing: String, timingColor: Color) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Text("${reminder.task}: ${reminder.jobTitle}${reminder.company.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()}",
            modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(timing, color = timingColor, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Workspace(component: ApplicationGraph) {
    val broadStatusTab = remember(component) { component.broadStatusTab() }
    val jobSearchTab = remember(component) { component.jobSearchTab() }
    val tasks = remember(broadStatusTab, jobSearchTab) { listOf(broadStatusTab, jobSearchTab) }
    broadStatusTab.KeepReplyChecksRunning()
    val preferences = remember { Preferences.userNodeForPackage(TaskTab::class.java) }
    val savedTitle = preferences.get("selectedTaskTab", tasks.first().title)
    val restoredIndex = tasks.indexOfFirst { it.title == savedTitle }.takeIf { it >= 0 } ?: 0
    var selected by rememberSaveable { mutableIntStateOf(restoredIndex) }
    val stateHolder = rememberSaveableStateHolder()
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column {
            ScrollableTabRow(
                selectedTabIndex = selected,
                edgePadding = 16.dp,
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                tasks.forEachIndexed { index, task ->
                    Tab(selected = selected == index, onClick = {
                        selected = index
                        preferences.put("selectedTaskTab", task.title)
                    },
                        text = { Text(task.title) })
                }
            }
            stateHolder.SaveableStateProvider(selected) {
                tasks[selected].Content()
            }
        }
    }
}

internal fun launchTMApp(component: ApplicationGraph, windowTitle: String) {
    application {
        val appIcon = painterResource(Res.drawable.tmapp_app_icon)
        Window(
            onCloseRequest = ::exitApplication,
            title = windowTitle,
            icon = appIcon,
            state = rememberWindowState(width = 1000.dp, height = 740.dp)
        ) {
            LaunchedEffect(window) { DarkTitleBar.apply(window) }
            BudgetValueTheme.Apply { Workspace(component) }
        }
    }
}

fun main() {
    val component = DaggerApplicationComponent.builder()
        .environmentModule(EnvironmentModule.real())
        .build()
    launchTMApp(component, "TMApp")
}

@Composable
private fun BroadStatusCard(
    title: String,
    verticalSpacing: androidx.compose.ui.unit.Dp = 8.dp,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Box(modifier.fillMaxWidth().padding(top = 20.dp)) {
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            modifier = Modifier.fillMaxWidth().padding(top = 20.dp)
        ) {
            SelectionContainer {
                Column(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 32.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(verticalSpacing),
                    content = content
                )
            }
        }
        BroadStatusCardTitle(
            title,
            Modifier.align(androidx.compose.ui.Alignment.TopStart).padding(start = 40.dp).offset(y = 6.dp)
        )
    }
}

@Composable
private fun BroadStatusCardTitle(text: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 13.sp),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
        )
    }
}
