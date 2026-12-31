package tmapp

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.Desktop
import java.net.URI

private data class JobStatusNotice(
    val message: String,
    val sourceTitle: String = "",
    val sourceUrl: String = ""
)

class JobSearchTab : TaskTab {
    override val title = "Job Search"
    private val service = JobSearchService()
    private var results by mutableStateOf<SearchResults?>(null)
    private var loading by mutableStateOf(false)
    private var error by mutableStateOf<String?>(null)
    private var browserError by mutableStateOf<String?>(null)
    private var confirmedClosedUrls by mutableStateOf(setOf<String>())
    private var checkingUrls by mutableStateOf(setOf<String>())
    private var statusByUrl by mutableStateOf(emptyMap<String, JobStatusNotice>())
    private var closedMessage by mutableStateOf<JobStatusNotice?>(null)

    private suspend fun load() {
        if (loading) return
        loading = true
        error = null
        try {
            results = withContext(Dispatchers.IO) { service.load() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            error = "Job boards are unavailable. Check your connection and reload."
        } finally {
            loading = false
        }
    }

    @Composable
    override fun Content() {
        var family by rememberSaveable { mutableStateOf("All roles") }
        var location by rememberSaveable { mutableStateOf("All locations") }
        var filter by rememberSaveable { mutableStateOf("") }
        var page by rememberSaveable { mutableIntStateOf(0) }
        val scope = rememberCoroutineScope()
        LaunchedEffect(Unit) { if (results == null) load() }
        val matches = remember(results, filter, family, location, confirmedClosedUrls) {
            JobMatcher.select(results?.jobs.orEmpty().filterNot { it.url in confirmedClosedUrls }, filter, family, location)
        }
        val pages = maxOf(1, (matches.size + 2) / 3)
        val currentPage = page.coerceIn(0, pages - 1)

        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Job Search", style = MaterialTheme.typography.headlineMedium)
            Text("Remote and Chicago-area opportunities ranked for your background",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Choice(family, listOf("All roles", "Android", "Software engineering", "Support", "QA automation", "Implementation / solutions")) {
                    family = it; page = 0
                }
                Choice(location, listOf("All locations", "Remote", "Local")) { location = it; page = 0 }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(filter, { filter = it; page = 0 }, Modifier.weight(1f),
                    label = { Text("Filter title, company or location") }, singleLine = true)
                FilledTonalButton(onClick = { scope.launch { load() } }, enabled = !loading) { Text("Reload") }
            }
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            val unavailable = results?.unavailable?.size ?: 0
            Text(if (loading) "Searching public job boards…" else "${matches.size} matches" +
                if (unavailable > 0) " · $unavailable feeds unavailable" else "",
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            closedMessage?.let { message ->
                Column {
                    Text(message.message, color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodyMedium)
                    if (message.sourceUrl.isNotBlank()) {
                        DisableSelection {
                            TextButton(onClick = { openUrl(message.sourceUrl) }) {
                                Text(message.sourceTitle.ifBlank { "Source" })
                            }
                        }
                    }
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(matches.drop(currentPage * 3).take(3), key = { it.job.url }) { match ->
                    JobCard(
                        match = match,
                        checking = match.job.url in checkingUrls,
                        status = statusByUrl[match.job.url],
                        onCheckStatus = { job ->
                            scope.launch {
                                checkingUrls = checkingUrls + job.url
                                statusByUrl = statusByUrl - job.url
                                closedMessage = null
                                try {
                                    val result = withContext(Dispatchers.IO) { service.checkAvailability(job) }
                                    when (result.availability) {
                                        JobAvailability.CLOSED -> {
                                            confirmedClosedUrls = confirmedClosedUrls + job.url
                                            closedMessage = JobStatusNotice(
                                                "${job.title} at ${job.company} was confirmed closed and removed." +
                                                    result.explanation.takeIf { it.isNotBlank() }?.let { " $it" }.orEmpty(),
                                                result.sourceTitle,
                                                result.sourceUrl
                                            )
                                        }
                                        JobAvailability.OPEN -> statusByUrl = statusByUrl + (job.url to JobStatusNotice(
                                            "ChatGPT says this posting appears open." +
                                                result.explanation.takeIf { it.isNotBlank() }?.let { " $it" }.orEmpty(),
                                            result.sourceTitle,
                                            result.sourceUrl
                                        ))
                                        JobAvailability.UNKNOWN -> statusByUrl = statusByUrl + (job.url to JobStatusNotice(
                                            result.explanation.ifBlank {
                                                "Could not confirm the posting status. It remains in results."
                                            },
                                            result.sourceTitle,
                                            result.sourceUrl
                                        ))
                                    }
                                } finally {
                                    checkingUrls = checkingUrls - job.url
                                }
                            }
                        },
                        onApply = { url ->
                            openUrl(url)
                        },
                        onOpenSource = { url ->
                            openUrl(url)
                        }
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                Text("Page ${currentPage + 1} of $pages", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.width(12.dp))
                TextButton(onClick = { page = currentPage - 1 }, enabled = currentPage > 0) { Text("Previous") }
                TextButton(onClick = { page = currentPage + 1 }, enabled = currentPage + 1 < pages) { Text("Next 3") }
            }
        }
        browserError?.let { url ->
            AlertDialog(onDismissRequest = { browserError = null }, title = { Text("Could not open browser") },
                text = { Text(url) }, confirmButton = { TextButton(onClick = { browserError = null }) { Text("Close") } })
        }
    }

    private fun openUrl(url: String) {
        try { Desktop.getDesktop().browse(URI.create(url)) }
        catch (_: Exception) { browserError = url }
    }
}

@Composable
private fun Choice(value: String, options: List<String>, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }) { Text("$value ▾") }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(option) }, onClick = { onSelect(option); expanded = false })
            }
        }
    }
}

@Composable
private fun JobCard(
    match: JobMatch,
    checking: Boolean,
    status: JobStatusNotice?,
    onCheckStatus: (Job) -> Unit,
    onApply: (String) -> Unit,
    onOpenSource: (String) -> Unit
) {
    val job = match.job
    Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(job.title, style = MaterialTheme.typography.titleLarge)
                    Text(job.company, style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.width(12.dp))
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Button(onClick = { onApply(job.url) }) { Text("Apply") }
                    DisableSelection {
                        TextButton(onClick = { onCheckStatus(job) }, enabled = !checking) {
                            Text(if (checking) "Checking…" else "Check status")
                        }
                    }
                }
            }
            Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.secondaryContainer) {
                Text("${match.rating} · ${match.family} · ${job.source}",
                    Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            Text(listOf(job.arrangement, job.location, job.employment.ifBlank { "Type not listed" },
                job.salary.ifBlank { "Pay not listed" }).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Why it fits · ${match.strengths}", style = MaterialTheme.typography.bodyMedium)
            Text("Check · ${match.cautions}", style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            status?.let { notice ->
                Text(notice.message, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary)
                if (notice.sourceUrl.isNotBlank()) {
                    DisableSelection {
                        TextButton(onClick = { onOpenSource(notice.sourceUrl) }) {
                            Text(notice.sourceTitle.ifBlank { "Source" })
                        }
                    }
                }
            }
        }
    }
}
