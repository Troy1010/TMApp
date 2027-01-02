package tmapp

import com.google.gson.Gson
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.SwingPanel
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.Font
import java.nio.file.Path
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit
import java.util.prefs.Preferences
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.SwingConstants
import javax.swing.SwingUtilities
import org.cef.browser.CefBrowser
import org.cef.handler.CefLoadHandlerAdapter
import me.friwi.jcefmaven.CefAppBuilder
import me.friwi.jcefmaven.MavenCefAppHandlerAdapter
import javax.inject.Inject

private data class JobStatusNotice(val message: String)

class JobSearchTab @Inject constructor(
    private val service: JobSearchService
) : TaskTab {
    override val title = "Job Search"
    private val preferences = Preferences.userNodeForPackage(JobSearchTab::class.java)
    private var results by mutableStateOf<SearchResults?>(null)
    private var loading by mutableStateOf(false)
    private var error by mutableStateOf<String?>(null)
    private var browserPanel by mutableStateOf<ChatGptBrowserPanel?>(null)
    private var chatGptPrompt by mutableStateOf<String?>(null)
    private var letterStatus by mutableStateOf("")
    private var savedLetter by mutableStateOf<Path?>(null)
    private var pendingLetter: String? = null
    private var chatGptRequestId by mutableLongStateOf(0L)
    private var statusByUrl by mutableStateOf(emptyMap<String, JobStatusNotice>())
    private var ignoredUrls by mutableStateOf(emptySet<String>())
    private var ignoredJobs by mutableStateOf(emptyList<IgnoredListing>())
    private var focusIgnoredNoteUrl by mutableStateOf<String?>(null)
    private var appliedListings by mutableStateOf(emptyList<AppliedListing>())
    private var appliedUrls by mutableStateOf(emptySet<String>())
    private var pendingIgnoreUrls by mutableStateOf(emptySet<String>())
    private var pendingAppliedListings by mutableStateOf(emptyMap<String, AppliedListing>())
    private var animatedEntryUrls by mutableStateOf(emptySet<String>())
    private var pendingUnignoreUrls by mutableStateOf(emptySet<String>())
    private var storageError by mutableStateOf<String?>(null)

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
        var lowerTab by rememberSaveable {
            val savedName = preferences.get("selectedSubTabName", null)
            val restoredIndex = savedName?.let { name ->
                if (name == "ChatGPT") 0
                else listOf("Base", "Applied", "Ignored", "ChatGPT").indexOf(name).takeIf { it >= 0 }
            } ?: 0
            mutableIntStateOf(restoredIndex)
        }
        val scope = rememberCoroutineScope()
        fun selectLowerTab(index: Int) {
            lowerTab = index
            preferences.put("selectedSubTabName", listOf("Base", "Applied", "Ignored", "ChatGPT")[index])
        }
        LaunchedEffect(lowerTab) {
            if (lowerTab == 3) ensureBrowserPanel()
        }
        LaunchedEffect(Unit) {
            ignoredJobs = withContext(Dispatchers.IO) { service.loadIgnoredListings() }
            ignoredUrls = ignoredJobs.mapTo(mutableSetOf()) { it.job.url }
            appliedListings = withContext(Dispatchers.IO) { service.loadAppliedListings() }
            appliedUrls = appliedListings.mapTo(mutableSetOf()) { it.job.url }
            if (results == null) load()
        }
        val rankedMatches = remember(results, filter, family, location) {
            JobMatcher.select(results?.jobs.orEmpty(), filter, family, location)
        }
        val matches = remember(rankedMatches, ignoredUrls, appliedUrls) {
            rankedMatches.filterNot { it.job.url in ignoredUrls || it.job.url in appliedUrls }
        }

        Column(Modifier.fillMaxSize()) {
            ScrollableTabRow(selectedTabIndex = lowerTab, edgePadding = 0.dp) {
                Tab(selected = lowerTab == 0, onClick = { selectLowerTab(0) }, text = { Text("Base") })
                Tab(selected = lowerTab == 1, onClick = { selectLowerTab(1) }, text = { Text("Applied") })
                Tab(selected = lowerTab == 2, onClick = { selectLowerTab(2) }, text = { Text("Ignored") })
                Tab(selected = lowerTab == 3, onClick = { selectLowerTab(3) }, text = { Text("ChatGPT") })
            }
            when (lowerTab) {
                0 -> Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Job Search", style = MaterialTheme.typography.headlineMedium)
                    Text("Remote and Chicago-area opportunities ranked for your background",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Choice(family, listOf("All roles", "Android", "Software engineering", "Support", "QA automation", "Implementation / solutions")) {
                            family = it
                        }
                        Choice(location, listOf("All locations", "Remote", "Local")) { location = it }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(filter, { filter = it }, Modifier.weight(1f),
                            label = { Text("Filter title, company or location") }, singleLine = true)
                        FilledTonalButton(onClick = { scope.launch { load() } }, enabled = !loading) { Text("Reload") }
                    }
                    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                    val unavailable = results?.unavailable?.size ?: 0
                    Text(if (loading) "Searching public job boards…" else "${matches.size} matches" +
                        if (unavailable > 0) " · $unavailable feeds unavailable" else "",
                        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
                    storageError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }

                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(matches, key = { it.job.url }) { match ->
                            val url = match.job.url
                            val animateOnEntry = url in animatedEntryUrls
                            val visibility = remember(url) { MutableTransitionState(!animateOnEntry) }
                            val pendingIgnore = url in pendingIgnoreUrls
                            val pendingApplied = pendingAppliedListings[url]
                            LaunchedEffect(pendingIgnore, pendingApplied, url in ignoredUrls, url in appliedUrls) {
                                visibility.targetState = !pendingIgnore && pendingApplied == null &&
                                    url !in ignoredUrls && url !in appliedUrls
                            }
                            LaunchedEffect(
                                visibility.currentState, visibility.isIdle, pendingIgnore, pendingApplied, animateOnEntry
                            ) {
                                if (!visibility.currentState && visibility.isIdle && pendingIgnore) {
                                    val nextIgnoredUrls = ignoredUrls + url
                                    val promotedUrls = matches.dropWhile { it.job.url != url }
                                        .drop(1).firstOrNull()?.job?.url?.let { setOf(it) }.orEmpty()
                                    animatedEntryUrls = animatedEntryUrls + promotedUrls
                                    ignoredUrls = nextIgnoredUrls
                                    ignoredJobs = (ignoredJobs.filterNot { it.job.url == url } + IgnoredListing(
                                        match.job, ignoredAt = System.currentTimeMillis()
                                    )).sortedByDescending { it.ignoredAt }
                                    pendingIgnoreUrls = pendingIgnoreUrls - url
                                    focusIgnoredNoteUrl = url
                                    selectLowerTab(2)
                                    storageError = null
                                    scope.launch {
                                        runCatching { withContext(Dispatchers.IO) { service.ignoreListing(match.job) } }
                                            .onFailure { storageError = "This listing was hidden, but TMApp couldn't save the ignore preference." }
                                    }
                                } else if (!visibility.currentState && visibility.isIdle && pendingApplied != null) {
                                    val nextAppliedUrls = appliedUrls + url
                                    val promotedUrls = matches.dropWhile { it.job.url != url }
                                        .drop(1).firstOrNull()?.job?.url?.let { setOf(it) }.orEmpty()
                                    animatedEntryUrls = animatedEntryUrls + promotedUrls
                                    appliedListings = listOf(pendingApplied) + appliedListings.filterNot { it.job.url == url }
                                    appliedUrls = nextAppliedUrls
                                    pendingAppliedListings = pendingAppliedListings - url
                                    storageError = null
                                    scope.launch {
                                        runCatching {
                                            withContext(Dispatchers.IO) { service.saveAppliedListing(pendingApplied) }
                                        }.onFailure {
                                            appliedListings = appliedListings.filterNot { it.job.url == url }
                                            appliedUrls = appliedUrls - url
                                            storageError = "The listing disappeared, but TMApp couldn't save it as applied."
                                        }
                                    }
                                } else if (visibility.currentState && visibility.isIdle && animateOnEntry) {
                                    animatedEntryUrls = animatedEntryUrls - url
                                }
                            }
                            AnimatedVisibility(
                                visibleState = visibility,
                                enter = expandVertically(animationSpec = tween(320)) + fadeIn(animationSpec = tween(220)),
                                exit = shrinkVertically(animationSpec = tween(320)) + fadeOut(animationSpec = tween(220)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                JobCard(
                                    match = match,
                                    status = statusByUrl[url],
                                    onGenerateCoverLetter = { job ->
                                        if (pendingLetter != null) return@JobCard
                                        pendingLetter = job.url
                                        val previous = chatGptRequestId
                                        fun notice(message: String) {
                                            statusByUrl = statusByUrl + (job.url to JobStatusNotice(message))
                                        }
                                        notice("Reading your TMAutoFill résumé and context…")
                                        scope.launch {
                                            val prompt = try {
                                                withContext(Dispatchers.IO) { service.coverLetterPrompt(job) }
                                            } catch (e: CancellationException) {
                                                throw e
                                            } catch (e: Exception) {
                                                notice(
                                                    (e as? ProfileError)?.message ?: "Could not prepare the cover letter."
                                                )
                                                return@launch
                                            } finally {
                                                pendingLetter = null
                                            }
                                            if (previous != chatGptRequestId) {
                                                notice("Request superseded.")
                                                return@launch
                                            }
                                            chatGptRequestId++
                                            val panel = ensureBrowserPanel()
                                            val tag = java.util.UUID.randomUUID().toString()
                                            val requestId = chatGptRequestId
                                            val reply = kotlinx.coroutines.CompletableDeferred<String>()
                                            panel.letters[tag] = reply
                                            savedLetter = null
                                            letterStatus = "Waiting for the letter for ${job.company}…"
                                            notice(letterStatus)
                                            chatGptPrompt = prompt + "\n\nFor PDF export, wrap only the complete letter between two plain lines: BEGIN-$tag and END-$tag. Omit the date and subject heading. No Markdown."
                                            panel.ask(chatGptPrompt, requestId)
                                            selectLowerTab(3)
                                            try {
                                                val letter = kotlinx.coroutines.withTimeoutOrNull(240000L) { reply.await() }
                                                if (letter == null) {
                                                    notice("No complete letter received. Check ChatGPT and retry.")
                                                    if (requestId == chatGptRequestId) letterStatus = "No complete letter received. Retry from Base."
                                                } else {
                                                    val pdf = withContext(Dispatchers.IO) { LetterPdf.save(job, letter) }
                                                    notice("Cover letter PDF saved for ${job.company}.")
                                                    if (requestId == chatGptRequestId) {
                                                        savedLetter = pdf
                                                        letterStatus = "PDF saved for ${job.company}"
                                                    }
                                                }
                                            } catch (e: CancellationException) {
                                                throw e
                                            } catch (_: Exception) {
                                                notice("Could not export this letter. Check the reply and retry.")
                                                if (requestId == chatGptRequestId) letterStatus = "PDF export failed. Retry from Base."
                                            } finally {
                                                panel.letters.remove(tag)
                                            }
                                            }
                                    },
                                    onCheckStatus = { job ->
                                        chatGptRequestId++
                                        chatGptPrompt = service.chatGptPrompt(job)
                                        ensureBrowserPanel().ask(chatGptPrompt, chatGptRequestId)
                                        selectLowerTab(3)
                                        statusByUrl = statusByUrl + (job.url to JobStatusNotice(
                                            "Prompt sent. Read ChatGPT's reply in the ChatGPT tab, then return to Base."
                                        ))
                                    },
                                    onValidate = { job ->
                                        chatGptRequestId++
                                        chatGptPrompt = service.validationPrompt(job)
                                        ensureBrowserPanel().ask(chatGptPrompt, chatGptRequestId)
                                        selectLowerTab(3)
                                        statusByUrl = statusByUrl + (job.url to JobStatusNotice(
                                            "Validation prompt sent to ChatGPT. Read the research in the ChatGPT tab."
                                        ))
                                    },
                                    onValidateEvergreen = { job ->
                                        chatGptRequestId++
                                        chatGptPrompt = service.evergreenRecruitmentPrompt(job)
                                        ensureBrowserPanel().ask(chatGptPrompt, chatGptRequestId)
                                        selectLowerTab(3)
                                        statusByUrl = statusByUrl + (job.url to JobStatusNotice(
                                            "Evergreen-recruitment prompt sent to ChatGPT. Read the research in the ChatGPT tab."
                                        ))
                                    },
                                    onApply = { applyUrl -> openUrl(applyUrl) },
                                    onMarkApplied = { appliedJob ->
                                        if (appliedJob.url !in appliedUrls && appliedJob.url !in pendingAppliedListings) {
                                            val applied = AppliedListing(appliedJob, System.currentTimeMillis())
                                            pendingAppliedListings = pendingAppliedListings + (appliedJob.url to applied)
                                        }
                                    },
                                    onIgnore = { ignoredJob ->
                                        pendingIgnoreUrls = pendingIgnoreUrls + ignoredJob.url
                                    }
                                )
                            }
                        }
                    }
                }
                3 -> Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("ChatGPT", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                        Text(letterStatus,
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        savedLetter?.let { path ->
                            TextButton(onClick = { java.awt.Desktop.getDesktop().open(path.toFile()) }) { Text("Open PDF") }
                        }
                    }
                    val panel = browserPanel
                    if (panel != null) {
                        SwingPanel(
                            modifier = Modifier.fillMaxSize(),
                            factory = { panel.also { it.ask(chatGptPrompt, chatGptRequestId) } },
                            update = { it.ask(chatGptPrompt, chatGptRequestId) }
                        )
                    }
                }
                1 -> Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Applied", style = MaterialTheme.typography.headlineMedium)
                    storageError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    if (appliedListings.isEmpty()) {
                        Text("No applied listings yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(appliedListings, key = { it.job.url }) { listing ->
                                AppliedListingCard(
                                    listing = listing,
                                    onRecruiterContactChange = { contact ->
                                        updateAppliedListing(listing, listing.copy(recruiterContact = contact), scope)
                                    },
                                    onOpenListing = { openUrl(listing.job.url) },
                                    onReachOutToRecruiter = { openRecruiterEmail(listing.job) },
                                    onFindRecruiter = {
                                        chatGptRequestId++
                                        chatGptPrompt = service.recruiterPrompt(listing.job)
                                        ensureBrowserPanel().ask(chatGptPrompt, chatGptRequestId)
                                        selectLowerTab(3)
                                    },
                                    onToggleReachedOut = {
                                        updateAppliedListing(listing, listing.copy(reachedOut = !listing.reachedOut), scope)
                                    },
                                    onToggleFollowUp = {
                                        updateAppliedListing(
                                            listing,
                                            listing.copy(followUpComplete = !listing.followUpComplete),
                                            scope
                                        )
                                    },
                                    onToggleReachedOutSkipped = {
                                        updateAppliedListing(
                                            listing,
                                            listing.copy(reachedOutSkipped = !listing.reachedOutSkipped),
                                            scope
                                        )
                                    },
                                    onToggleFollowUpSkipped = {
                                        updateAppliedListing(
                                            listing,
                                            listing.copy(followUpSkipped = !listing.followUpSkipped),
                                            scope
                                        )
                                    },
                                    onUnmarkApplied = {
                                        appliedListings = appliedListings.filterNot { it.job.url == listing.job.url }
                                        appliedUrls = appliedUrls - listing.job.url
                                        storageError = null
                                        scope.launch {
                                            runCatching { withContext(Dispatchers.IO) { service.unmarkApplied(listing.job.url) } }
                                                .onFailure {
                                                    appliedListings = (appliedListings + listing).distinctBy { it.job.url }
                                                        .sortedByDescending { it.appliedAt }
                                                    appliedUrls = appliedUrls + listing.job.url
                                                    storageError = "TMApp couldn't save the unmark change."
                                                }
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
                2 -> Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Ignored", style = MaterialTheme.typography.headlineMedium)
                    storageError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    if (ignoredJobs.isEmpty()) {
                        Text("No ignored listings.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(ignoredJobs, key = { it.job.url }) { listing ->
                                val job = listing.job
                                val unignoring = job.url in pendingUnignoreUrls
                                val visibility = remember(job.url) { MutableTransitionState(true) }
                                LaunchedEffect(unignoring) {
                                    visibility.targetState = !unignoring
                                }
                                LaunchedEffect(visibility.currentState, visibility.isIdle, unignoring) {
                                    if (!visibility.currentState && visibility.isIdle && unignoring) {
                                        ignoredJobs = ignoredJobs.filterNot { it.job.url == job.url }
                                        ignoredUrls = ignoredUrls - job.url
                                        pendingUnignoreUrls = pendingUnignoreUrls - job.url
                                        storageError = null
                                        selectLowerTab(0)
                                        scope.launch {
                                            runCatching { withContext(Dispatchers.IO) { service.unignoreListing(job.url) } }
                                                .onFailure {
                                                    ignoredJobs = (ignoredJobs + listing).distinctBy { it.job.url }
                                                        .sortedByDescending { it.ignoredAt }
                                                    ignoredUrls = ignoredUrls + job.url
                                                    storageError = "TMApp couldn't save the unignore change."
                                                }
                                        }
                                    }
                                }
                                AnimatedVisibility(
                                    visibleState = visibility,
                                    exit = shrinkVertically(animationSpec = tween(320)) + fadeOut(animationSpec = tween(220)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    IgnoredListingCard(
                                        listing = listing,
                                        unignoring = unignoring,
                                        focusNote = focusIgnoredNoteUrl == job.url,
                                        onNoteFocusHandled = {
                                            if (focusIgnoredNoteUrl == job.url) focusIgnoredNoteUrl = null
                                        },
                                        onUnignore = { pendingUnignoreUrls = pendingUnignoreUrls + job.url },
                                        onOpenListing = { openUrl(job.url) },
                                        onSaveNote = { note ->
                                            val updated = listing.copy(note = note)
                                            ignoredJobs = ignoredJobs.map { if (it.job.url == job.url) updated else it }
                                            storageError = null
                                            scope.launch {
                                                runCatching { withContext(Dispatchers.IO) { service.saveIgnoredNote(job.url, note) } }
                                                    .onFailure { storageError = "TMApp couldn't save the note for this listing." }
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
    }

    private fun ensureBrowserPanel(): ChatGptBrowserPanel {
        val existing = browserPanel
        if (existing != null) return existing
        return ChatGptBrowserPanel().also { browserPanel = it }
    }

    private fun openUrl(url: String) {
        try { java.awt.Desktop.getDesktop().browse(java.net.URI.create(url)) }
        catch (_: Exception) { }
    }

    private fun openRecruiterEmail(job: Job) {
        val recipient = runCatching {
            val copiedText = java.awt.Toolkit.getDefaultToolkit().systemClipboard
                .getData(java.awt.datatransfer.DataFlavor.stringFlavor) as? String
            Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""")
                .find(copiedText.orEmpty())?.value
        }.getOrNull().orEmpty()
        val subject = "Following up: ${job.title}${job.company.takeIf { it.isNotBlank() }?.let { " at $it" }.orEmpty()}"
        val body = """Hello,

I recently applied for the ${job.title} role${job.company.takeIf { it.isNotBlank() }?.let { " at $it" }.orEmpty()} and wanted to express my continued interest. If you are the right person to contact, I would appreciate the opportunity to discuss the position.

Job posting: ${job.url}

Thank you,
Troy Swanson"""
        fun encode(value: String) = URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20")
        val mailto = java.net.URI.create("mailto:$recipient?subject=${encode(subject)}&body=${encode(body)}")
        try {
            java.awt.Desktop.getDesktop().mail(mailto)
        } catch (_: Exception) {
            try { java.awt.Desktop.getDesktop().browse(mailto) }
            catch (_: Exception) { }
        }
    }

    private fun updateAppliedListing(
        previous: AppliedListing,
        updated: AppliedListing,
        scope: kotlinx.coroutines.CoroutineScope
    ) {
        appliedListings = appliedListings.map { if (it.job.url == updated.job.url) updated else it }
        storageError = null
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { service.saveAppliedListing(updated) } }
                .onFailure {
                    appliedListings = appliedListings.map { if (it.job.url == previous.job.url) previous else it }
                    storageError = "TMApp couldn't save the applied listing task status."
                }
        }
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
    status: JobStatusNotice?,
    onGenerateCoverLetter: (Job) -> Unit,
    onCheckStatus: (Job) -> Unit,
    onValidate: (Job) -> Unit,
    onValidateEvergreen: (Job) -> Unit,
    onApply: (String) -> Unit,
    onMarkApplied: (Job) -> Unit,
    onIgnore: (Job) -> Unit
) {
    val job = match.job
    Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainer), modifier = Modifier.fillMaxWidth()) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val actionsBesideText = maxWidth >= 820.dp
            Column(
                Modifier.fillMaxWidth().padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    SelectionContainer(Modifier.weight(1f)) {
                        Column(Modifier.fillMaxWidth()) {
                            Text(job.title, style = MaterialTheme.typography.titleLarge)
                            Text(job.company, style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    DisableSelection { Button(onClick = { onApply(job.url) }) { Text("Link") } }
                }

                if (actionsBesideText) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                        SelectionContainer(Modifier.weight(1f)) {
                            JobCardDetails(match, status, Modifier.fillMaxWidth())
                        }
                        Spacer(Modifier.width(16.dp))
                        JobCardActions(job, Modifier.widthIn(max = 520.dp), onGenerateCoverLetter, onCheckStatus, onValidate, onValidateEvergreen, onMarkApplied, onIgnore)
                    }
                } else {
                    SelectionContainer { JobCardDetails(match, status, Modifier.fillMaxWidth()) }
                    JobCardActions(job, Modifier.fillMaxWidth(), onGenerateCoverLetter, onCheckStatus, onValidate, onValidateEvergreen, onMarkApplied, onIgnore)
                }
            }
        }
    }
}

@Composable
private fun JobCardDetails(
    match: JobMatch,
    status: JobStatusNotice?,
    modifier: Modifier
) {
    val job = match.job
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.secondaryContainer) {
            Text("${match.rating} · ${match.family} · ${job.source}", Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
        }
        Text(listOf(job.arrangement, job.location.takeUnless { it.equals("United States", true) }.orEmpty(),
            job.employment.ifBlank { "Type not listed" }, job.salary.ifBlank { "Pay not listed" })
            .filter { it.isNotBlank() }.joinToString(" · "),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Why it fits · ${match.strengths}", style = MaterialTheme.typography.bodyMedium)
        status?.let { Text(it.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
        Text("Check · ${match.cautions}", style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun JobCardActions(
    job: Job,
    modifier: Modifier,
    onGenerateCoverLetter: (Job) -> Unit,
    onCheckStatus: (Job) -> Unit,
    onValidate: (Job) -> Unit,
    onValidateEvergreen: (Job) -> Unit,
    onMarkApplied: (Job) -> Unit,
    onIgnore: (Job) -> Unit
) {
    Column(
        modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        horizontalAlignment = Alignment.End
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            DisableSelection {
                FilledTonalButton(onClick = { onGenerateCoverLetter(job) }) {
                    Text("Generate Cover Letter")
                }
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DisableSelection { OutlinedButton(onClick = { onValidate(job) }) { Text("Validate") } }
            DisableSelection {
                OutlinedButton(onClick = { onValidateEvergreen(job) }) {
                    Text("Validate evergreen-recruitment")
                }
            }
            DisableSelection { TextButton(onClick = { onCheckStatus(job) }) { Text("Check status") } }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End)) {
            DisableSelection { OutlinedButton(onClick = { onMarkApplied(job) }) { Text("Applied") } }
            DisableSelection { TextButton(onClick = { onIgnore(job) }) { Text("Ignore") } }
        }
    }
}

@Composable
private fun AppliedListingCard(
    listing: AppliedListing,
    onRecruiterContactChange: (String) -> Unit,
    onOpenListing: () -> Unit,
    onReachOutToRecruiter: () -> Unit,
    onFindRecruiter: () -> Unit,
    onToggleReachedOut: () -> Unit,
    onToggleFollowUp: () -> Unit,
    onToggleReachedOutSkipped: () -> Unit,
    onToggleFollowUpSkipped: () -> Unit,
    onUnmarkApplied: () -> Unit
) {
    var showNotImplemented by remember { mutableStateOf(false) }
    val job = listing.job
    val focusManager = LocalFocusManager.current
    var recruiterContactValue by remember(job.url) {
        mutableStateOf(TextFieldValue(listing.recruiterContact.orEmpty()))
    }
    val appliedLocalDate = Instant.ofEpochMilli(listing.appliedAt).atZone(ZoneId.systemDefault()).toLocalDate()
    val appliedDate = appliedLocalDate.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
    val daysSinceApplied = ChronoUnit.DAYS.between(appliedLocalDate, LocalDate.now())
    val relativeAppliedDate = when {
        daysSinceApplied < 0 -> "in ${-daysSinceApplied} day${if (daysSinceApplied == -1L) "" else "s"}"
        daysSinceApplied == 0L -> "today"
        else -> "$daysSinceApplied day${if (daysSinceApplied == 1L) "" else "s"} ago"
    }
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            SelectionContainer(Modifier.weight(1f)) {
              Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                  Text(job.title, style = MaterialTheme.typography.titleLarge)
                  if (job.company.isNotBlank()) Text(job.company, style = MaterialTheme.typography.bodyMedium,
                      color = MaterialTheme.colorScheme.onSurfaceVariant)
                  Text("Applied $appliedDate · $relativeAppliedDate", style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant)
                  val details = listOf(job.arrangement, job.location, job.employment, job.salary)
                      .filter { it.isNotBlank() && !it.equals("United States", true) }.joinToString(" · ")
                  if (details.isNotBlank()) Text(details, style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant)
              }
            }
            Spacer(Modifier.width(12.dp))
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                DisableSelection { Button(onClick = onOpenListing) { Text("Link") } }
                DisableSelection { TextButton(onClick = onUnmarkApplied) { Text("Unmark") } }
            }
          }
          Row(
              Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
          ) {
              DisableSelection { OutlinedButton(onClick = onFindRecruiter) { Text("Find recruiter") } }
              DisableSelection { OutlinedButton(onClick = onReachOutToRecruiter) { Text("Email recruiter") } }
              DisableSelection { OutlinedButton(onClick = { showNotImplemented = true }) { Text("Follow-up") } }
          }
          OutlinedTextField(
              value = recruiterContactValue,
              onValueChange = { value ->
                  recruiterContactValue = value
                  onRecruiterContactChange(value.text)
              },
              label = { Text("Recruiter email or contact info") },
              modifier = Modifier.fillMaxWidth().onPreviewKeyEvent { event ->
                  if (event.key == Key.Enter && event.type == KeyEventType.KeyDown) {
                      if (event.isShiftPressed) {
                          val current = recruiterContactValue
                          val start = minOf(current.selection.start, current.selection.end)
                          val end = maxOf(current.selection.start, current.selection.end)
                          val updatedText = current.text.substring(0, start) + "\n" + current.text.substring(end)
                          recruiterContactValue = current.copy(
                              text = updatedText,
                              selection = TextRange(start + 1)
                          )
                          onRecruiterContactChange(updatedText)
                      } else {
                          focusManager.clearFocus()
                      }
                      true
                  } else {
                      false
                  }
              },
              minLines = 2,
              maxLines = 3
          )
          Surface(
              shape = RoundedCornerShape(12.dp),
              color = MaterialTheme.colorScheme.surfaceContainerLow,
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
          ) {
              Column(Modifier.padding(end = 16.dp)) {
                  AppliedTaskRow(
                      label = "Reached out to recruiter",
                      appliedDate = appliedLocalDate,
                      earliestDay = 0,
                      latestDay = 0,
                      checked = listing.reachedOut,
                      skipped = listing.reachedOutSkipped,
                      onCheckedChange = onToggleReachedOut,
                      onToggleSkipped = onToggleReachedOutSkipped
                  )
                  AppliedTaskRow(
                      label = "Follow-up",
                      appliedDate = appliedLocalDate,
                      earliestDay = 6,
                      latestDay = 8,
                      checked = listing.followUpComplete,
                      skipped = listing.followUpSkipped,
                      onCheckedChange = onToggleFollowUp,
                      onToggleSkipped = onToggleFollowUpSkipped
                  )
              }
          }
        }
    }
    if (showNotImplemented) {
        AlertDialog(
            onDismissRequest = { showNotImplemented = false },
            text = { Text("Not yet implemented") },
            confirmButton = {
                TextButton(onClick = { showNotImplemented = false }) { Text("OK") }
            }
        )
    }
}

@Composable
@OptIn(ExperimentalComposeUiApi::class)
private fun AppliedTaskRow(
    label: String,
    appliedDate: LocalDate,
    earliestDay: Int,
    latestDay: Int,
    checked: Boolean,
    skipped: Boolean,
    onCheckedChange: () -> Unit,
    onToggleSkipped: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    Box(
        Modifier.pointerInput(skipped) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.type == PointerEventType.Press && event.button == PointerButton.Secondary) {
                        menuExpanded = true
                        event.changes.forEach { it.consume() }
                    }
                }
            }
        }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (skipped) {
                Box(Modifier.size(48.dp).clickable { onToggleSkipped() }, contentAlignment = Alignment.Center) {
                    Canvas(Modifier.size(18.dp)) {
                        drawRoundRect(
                            color = Color(0xFF858585),
                            cornerRadius = CornerRadius(3.dp.toPx())
                        )
                        drawLine(
                            color = Color(0xFF303030),
                            start = Offset(size.width * 0.28f, size.height / 2),
                            end = Offset(size.width * 0.72f, size.height / 2),
                            strokeWidth = 2.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                }
            } else {
                Checkbox(checked = checked, onCheckedChange = { onCheckedChange() })
            }
            SelectionContainer {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(label, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.width(8.dp))
                    TaskDueLabel(appliedDate, earliestDay, latestDay, checked, skipped)
                }
            }
        }
        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
            DropdownMenuItem(
                text = { Text(if (skipped) "Restore task" else "Skip") },
                onClick = {
                    menuExpanded = false
                    onToggleSkipped()
                }
            )
        }
    }
}

@Composable
private fun TaskDueLabel(
    appliedDate: LocalDate,
    earliestDay: Int,
    latestDay: Int,
    completed: Boolean,
    skipped: Boolean
) {
    val today = LocalDate.now()
    val earliestDate = appliedDate.plusDays(earliestDay.toLong())
    val latestDate = appliedDate.plusDays(latestDay.toLong())
    val (label, color) = when {
        skipped -> "Skipped" to Color(0xFFB0B0B0)
        completed -> "Done" to Color(0xFF66BB6A)
        today.isBefore(earliestDate) -> {
            val days = ChronoUnit.DAYS.between(today, earliestDate)
            "In $days day${if (days == 1L) "" else "s"}" to Color(0xFFB0B0B0)
        }
        today.isAfter(latestDate) -> {
            val days = ChronoUnit.DAYS.between(latestDate, today)
            "$days day${if (days == 1L) "" else "s"} overdue" to Color(0xFFEF5350)
        }
        else -> "Due today" to Color(0xFFFFD54F)
    }
    Text(label, style = MaterialTheme.typography.bodySmall, color = color)
}

@Composable
private fun IgnoredListingCard(
    listing: IgnoredListing,
    unignoring: Boolean,
    focusNote: Boolean,
    onNoteFocusHandled: () -> Unit,
    onUnignore: () -> Unit,
    onOpenListing: () -> Unit,
    onSaveNote: (String) -> Unit
) {
    val job = listing.job
    val focusManager = LocalFocusManager.current
    var note by remember(job.url) { mutableStateOf(listing.note) }
    val noteFocusRequester = remember(job.url) { FocusRequester() }
    LaunchedEffect(focusNote) {
        if (focusNote) {
            androidx.compose.runtime.withFrameNanos { }
            noteFocusRequester.requestFocus()
            onNoteFocusHandled()
        }
    }
    val ignoredWhen = if (listing.ignoredAt > 0L) {
        val ignoredDate = Instant.ofEpochMilli(listing.ignoredAt).atZone(ZoneId.systemDefault()).toLocalDate()
        val formattedDate = ignoredDate.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
        val daysAgo = ChronoUnit.DAYS.between(ignoredDate, LocalDate.now())
        val relative = when {
            daysAgo < 0 -> "in ${-daysAgo} day${if (daysAgo == -1L) "" else "s"}"
            daysAgo == 0L -> "today"
            else -> "$daysAgo day${if (daysAgo == 1L) "" else "s"} ago"
        }
        "Ignored $formattedDate · $relative"
    } else "Ignored date not recorded"
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                SelectionContainer {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(job.title, style = MaterialTheme.typography.titleLarge)
                        if (job.company.isNotBlank()) Text(job.company, style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(ignoredWhen, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        val details = listOf(job.arrangement, job.location, job.employment, job.salary)
                            .filter { it.isNotBlank() && !it.equals("United States", true) }.joinToString(" · ")
                        if (details.isNotBlank()) Text(details, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        DisableSelection { TextButton(onClick = onOpenListing, contentPadding = PaddingValues(0.dp)) { Text("Open listing") } }
                    }
                }
                Spacer(Modifier.width(12.dp))
                DisableSelection { OutlinedButton(onClick = onUnignore, enabled = !unignoring) { Text("Unignore") } }
            }
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                modifier = Modifier.fillMaxWidth().focusRequester(noteFocusRequester),
                label = { Text("Why did you ignore this listing?") },
                minLines = 2,
                maxLines = 4
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                DisableSelection { TextButton(onClick = { onSaveNote(note.trim()) }) { Text("Save note") } }
            }
        }
    }
}

/** Chromium browser hosted by Swing; initialization and native runtime download happen only on demand. */
private class ChatGptBrowserPanel : JPanel(BorderLayout()) {
    val letters = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.CompletableDeferred<String>>()
    @Volatile private var browser: CefBrowser? = null
    @Volatile private var pendingPrompt: String? = null
    @Volatile private var pendingRequestId = -1L
    @Volatile private var pageReady = false
    @Volatile private var lastRequestId = -1L

    init {
        background = java.awt.Color(30, 30, 30)
        preferredSize = Dimension(900, 504)
        val label = JLabel("Starting embedded browser…", SwingConstants.CENTER)
        label.foreground = java.awt.Color.WHITE
        label.font = label.font.deriveFont(Font.PLAIN, 14f)
        add(label, BorderLayout.CENTER)
        Thread({ initializeBrowser() }, "tmapp-chatgpt-browser-init").apply { isDaemon = true; start() }
    }

    fun ask(prompt: String?, requestId: Long) {
        if (prompt.isNullOrBlank() || requestId == lastRequestId) return
        lastRequestId = requestId
        pendingPrompt = prompt
        pendingRequestId = requestId
        if (pageReady) {
            pendingPrompt = null
            browser?.let { cefBrowser ->
                SwingUtilities.invokeLater { submitPrompt(cefBrowser, prompt, requestId) }
            }
        }
    }

    private fun submitPrompt(cefBrowser: CefBrowser, prompt: String, requestId: Long) {
        val frame = cefBrowser.mainFrame ?: return
        submitPrompt(frame, prompt, requestId)
    }

    private fun submitPrompt(frame: org.cef.browser.CefFrame, prompt: String, requestId: Long) {
        val promptLiteral = Gson().toJson(prompt)
        val script = """
            (() => {
              if (location.origin !== 'https://chatgpt.com') return;
              const prompt = $promptLiteral;
              const requestId = $requestId;
              if (window.__tmappPromptTimer) clearInterval(window.__tmappPromptTimer);
              let attempts = 0;
              window.__tmappPromptTimer = setInterval(() => {
                attempts++;
                const editor = document.querySelector('#prompt-textarea')
                  || document.querySelector('[contenteditable="true"]')
                  || document.querySelector('textarea');
                if (!editor) {
                  if (attempts > 60) clearInterval(window.__tmappPromptTimer);
                  return;
                }
                editor.focus();
                if (editor.isContentEditable) {
                  document.execCommand('selectAll', false, null);
                  document.execCommand('insertText', false, prompt);
                } else {
                  const proto = editor.tagName === 'TEXTAREA' ? HTMLTextAreaElement.prototype : HTMLInputElement.prototype;
                  const setter = Object.getOwnPropertyDescriptor(proto, 'value')?.set;
                  if (setter) setter.call(editor, prompt); else editor.value = prompt;
                  editor.dispatchEvent(new InputEvent('input', { bubbles: true, inputType: 'insertText', data: prompt }));
                }
                const entered = (editor.value || editor.innerText || '').trim();
                const send = document.querySelector('button[data-testid="send-button"]')
                  || [...document.querySelectorAll('button')].find(button => /send/i.test(button.getAttribute('aria-label') || ''));
                if (entered && send && !send.disabled) {
                  const tag = prompt.match(/BEGIN-([a-f0-9-]{36}) and END-/)?.[1];
                  send.click();
                  if (tag) {
                    let ticks = 0;
                    const watch = setInterval(() => {
                      if (++ticks > 460) return clearInterval(watch);
                      const turns = [...document.querySelectorAll('[data-message-author-role]')];
                      const index = turns.findIndex(n => n.dataset.messageAuthorRole === 'user' && n.textContent.includes(tag));
                      if (index < 0) return;
                      for (const turn of turns.slice(index+1)) {
                        if (turn.dataset.messageAuthorRole === 'user') break;
                        if (turn.dataset.messageAuthorRole !== 'assistant') continue;
                        const text = (turn.querySelector('.markdown') || turn).innerText.trim();
                        const start = 'BEGIN-'+tag, end = 'END-'+tag;
                        if (!text.startsWith(start) || !text.endsWith(end)) continue;
                        const body = text.slice(start.length,-end.length).trim();
                        if (body.length < 250 || !window.cefQuery) continue;
                        clearInterval(watch);
                        window.cefQuery({request:tag+'\n'+body,onSuccess:()=>{},onFailure:()=>{}});
                        break;
                      }
                    },500);
                  }
                  clearInterval(window.__tmappPromptTimer);
                } else if (attempts > 60) {
                  clearInterval(window.__tmappPromptTimer);
                }
              }, 500);
            })();
        """.trimIndent()
        frame.executeJavaScript(script, "https://chatgpt.com/", 0)
    }

    private fun initializeBrowser() {
        try {
            val installDir = Path.of(System.getProperty("user.home"), ".tmapp", "jcef-runtime").toFile()
            val profileDir = Path.of(System.getProperty("user.home"), ".tmapp", "chatgpt-browser").toFile()
            profileDir.mkdirs()
            val builder = CefAppBuilder()
            builder.setInstallDir(installDir)
            builder.cefSettings.cache_path = profileDir.absolutePath
            builder.cefSettings.windowless_rendering_enabled = false
            builder.setAppHandler(object : MavenCefAppHandlerAdapter() {})
            val cefApp = builder.build()
            val cefClient = cefApp.createClient()
            cefClient.addMessageRouter(org.cef.browser.CefMessageRouter.create(object : org.cef.handler.CefMessageRouterHandlerAdapter() {
                override fun onQuery(browser: CefBrowser, frame: org.cef.browser.CefFrame, queryId: Long,
                                     request: String, persistent: Boolean, callback: org.cef.callback.CefQueryCallback): Boolean {
                    if (!frame.isMain || !frame.url.startsWith("https://chatgpt.com/")) return false
                    val tag = request.substringBefore('\n')
                    val reply = letters[tag] ?: return false
                    val body = request.substringAfter('\n', "").trim()
                    if (body.length !in 250..6000 || body.contains(tag)) return false
                    reply.complete(body)
                    callback.success("saved")
                    return true
                }
            }))
            cefClient.addLoadHandler(object : CefLoadHandlerAdapter() {
                override fun onLoadStart(cefBrowser: CefBrowser, frame: org.cef.browser.CefFrame, transitionType: org.cef.network.CefRequest.TransitionType) {
                    if (frame.isMain) pageReady = false
                }
                override fun onLoadEnd(cefBrowser: CefBrowser, frame: org.cef.browser.CefFrame, httpStatusCode: Int) {
                    if (!frame.isMain) return
                    pageReady = true
                    val prompt = pendingPrompt ?: return
                    val requestId = pendingRequestId
                    pendingPrompt = null
                    submitPrompt(frame, prompt, requestId)
                }
            })
            val cefBrowser = cefClient.createBrowser("https://chatgpt.com/", false, false)
            browser = cefBrowser
            SwingUtilities.invokeLater {
                removeAll()
                add(cefBrowser.uiComponent, BorderLayout.CENTER)
                revalidate()
                repaint()
            }
        } catch (e: Exception) {
            SwingUtilities.invokeLater {
                removeAll()
                val label = JLabel("Could not start ChatGPT's embedded browser: ${e.message ?: "browser initialization failed"}", SwingConstants.CENTER)
                label.foreground = java.awt.Color.WHITE
                add(label, BorderLayout.CENTER)
                revalidate()
                repaint()
            }
        }
    }
}
