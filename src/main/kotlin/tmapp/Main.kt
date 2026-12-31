package tmapp

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import java.util.prefs.Preferences
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.Dispatchers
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

    @Composable
    override fun Content() {
        var appliedListings by remember { mutableStateOf<List<AppliedListing>?>(null) }
        var loadError by remember { mutableStateOf(false) }
        var refreshKey by remember { mutableIntStateOf(0) }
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
                    if (!listing.reachedOut) add(AppliedTaskReminder(
                        listing.job.company, listing.job.title, "Reached out to recruiter", appliedDate, appliedDate
                    ))
                    if (!listing.followUpComplete) add(AppliedTaskReminder(
                        listing.job.company, listing.job.title, "Follow-up",
                        appliedDate.plusDays(6), appliedDate.plusDays(8)
                    ))
                }
            }.sortedBy { it.dueStart }
        }
        val dueNow = reminders.filter { !today.isBefore(it.dueStart) && !today.isAfter(it.dueEnd) }
        val overdue = reminders.filter { today.isAfter(it.dueEnd) }
        val upcoming = reminders.filter { today.isBefore(it.dueStart) }

        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text("Broad Status", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = { refreshKey++ }) { Text("Refresh") }
            }
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Applied tasks", style = MaterialTheme.typography.titleLarge)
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
                            Text("Nothing due today. Coming up:", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            val nextDate = upcoming.first().dueStart
                            upcoming.filter { it.dueStart == nextDate }.forEach {
                                val days = ChronoUnit.DAYS.between(today, it.dueStart)
                                AppliedReminderLine(it, "In $days day${if (days == 1L) "" else "s"}", Color(0xFFB0B0B0))
                            }
                        }
                        else -> Text("Nothing to do in Applied right now.", color = MaterialTheme.colorScheme.onSurfaceVariant)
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
    SelectionContainer {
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
}

fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "TMApp",
        state = rememberWindowState(width = 1000.dp, height = 740.dp)
    ) {
        LaunchedEffect(window) { DarkTitleBar.apply(window) }
        BudgetValueTheme.Apply { Workspace() }
    }
}
