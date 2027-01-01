package tmapp

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

private class BroadStatusTab : TaskTab {
    override val title = "Broad Status"
    private val service = JobSearchService()
    private val gmail = GmailService()

    @Composable
    override fun Content() {
        var appliedListings by remember { mutableStateOf<List<AppliedListing>?>(null) }
        var loadError by remember { mutableStateOf(false) }
        var refreshKey by remember { mutableIntStateOf(0) }
        var gmailClientId by remember { mutableStateOf(gmail.savedClientId) }
        var gmailConnected by remember { mutableStateOf(gmail.isConnected) }
        var gmailBusy by remember { mutableStateOf(false) }
        var gmailMessage by remember { mutableStateOf<String?>(null) }
        var emailScanComplete by remember { mutableStateOf(false) }
        var emailResponses by remember { mutableStateOf(emptyList<JobEmailResponse>()) }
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
            BroadStatusCard("Applied tasks") {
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

            BroadStatusCard("Gmail responses", verticalSpacing = 12.dp) {
                    Text(
                        "TMApp scans for incoming messages that mention an applied job's company or title. Access is read-only; TMApp won't send, change, or delete email.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!gmailConnected) {
                        OutlinedTextField(
                            value = gmailClientId,
                            onValueChange = { gmailClientId = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Google OAuth Desktop app client ID") },
                            singleLine = true,
                            enabled = !gmailBusy
                        )
                        Text(
                            "Set up the Gmail API and a Desktop app OAuth client in Google Cloud, then paste its client ID here. Google sign-in opens in your browser.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            enabled = !gmailBusy && gmailClientId.isNotBlank(),
                            onClick = {
                                gmailBusy = true
                                gmailMessage = "Waiting for Google sign-in…"
                                scope.launch {
                                    try {
                                        withContext(Dispatchers.IO) { gmail.connect(gmailClientId.trim()) }
                                        gmailConnected = true
                                        gmailMessage = "Gmail connected with read-only access."
                                    } catch (e: Exception) {
                                        gmailMessage = e.message ?: "Gmail connection failed."
                                    } finally {
                                        gmailBusy = false
                                    }
                                }
                            }
                        ) { Text(if (gmailBusy) "Connecting…" else "Connect Gmail") }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Text("Connected · read-only", modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.primary)
                            FilledTonalButton(
                                enabled = !gmailBusy && appliedListings != null,
                                onClick = {
                                    gmailBusy = true
                                    gmailMessage = "Scanning Gmail for possible job replies…"
                                    scope.launch {
                                        try {
                                            emailResponses = withContext(Dispatchers.IO) {
                                                gmail.findReplies(appliedListings.orEmpty())
                                            }
                                            emailScanComplete = true
                                            gmailMessage = "Gmail scan complete. Check the matches below."
                                        } catch (e: Exception) {
                                            gmailMessage = e.message ?: "Gmail scan failed."
                                        } finally {
                                            gmailBusy = false
                                        }
                                    }
                                }
                            ) { Text(if (gmailBusy) "Scanning…" else "Check for replies") }
                            TextButton(onClick = {
                                gmail.disconnect()
                                gmailConnected = false
                                emailScanComplete = false
                                emailResponses = emptyList()
                                gmailMessage = "Gmail disconnected."
                            }, enabled = !gmailBusy) { Text("Disconnect") }
                        }
                    }
                    gmailMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    if (emailScanComplete) {
                        if (emailResponses.isEmpty()) {
                            Text("No possible replies matching your applied jobs were found.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            Text("Possible job-related replies · verify each match", style = MaterialTheme.typography.titleSmall)
                            emailResponses.forEach { response ->
                                HorizontalDivider()
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text("${response.job.title} · ${response.job.company}", style = MaterialTheme.typography.labelLarge)
                                    Text("${response.subject} — ${response.sender}", style = MaterialTheme.typography.bodyMedium)
                                    val received = java.time.Instant.ofEpochMilli(response.receivedAt)
                                        .atZone(java.time.ZoneId.systemDefault())
                                        .format(java.time.format.DateTimeFormatter.ofPattern("MMM d, yyyy h:mm a"))
                                    Text("$received · ${response.snippet}", style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    TextButton(onClick = {
                                        runCatching {
                                            java.awt.Desktop.getDesktop().browse(
                                                java.net.URI.create("https://mail.google.com/mail/u/0/#all/${response.threadId}")
                                            )
                                        }
                                    }) { Text("Open in Gmail") }
                                }
                            }
                        }
                    }
            }
        }
    }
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
private fun Workspace() {
    val tasks = remember { listOf(BroadStatusTab(), JobSearchTab()) }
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

fun main() = application {
    val appIcon = painterResource(Res.drawable.tmapp_app_icon)
    Window(
        onCloseRequest = ::exitApplication,
        title = "TMApp",
        icon = appIcon,
        state = rememberWindowState(width = 1000.dp, height = 740.dp)
    ) {
        LaunchedEffect(window) { DarkTitleBar.apply(window) }
        BudgetValueTheme.Apply { Workspace() }
    }
}

@Composable
private fun BroadStatusCard(
    title: String,
    verticalSpacing: androidx.compose.ui.unit.Dp = 8.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    Box(Modifier.fillMaxWidth().padding(top = 20.dp)) {
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            modifier = Modifier.fillMaxWidth().padding(top = 20.dp)
        ) {
            Column(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 32.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(verticalSpacing),
                content = content
            )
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