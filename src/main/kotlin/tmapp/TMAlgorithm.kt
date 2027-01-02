package tmapp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.Desktop
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpRequest
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import org.w3c.dom.Element
import org.xml.sax.InputSource
import tmapp.environment.HttpClientWrapper
import tmapp.environment.PreferencesWrapper
import java.io.StringReader
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

internal data class TMAlgorithmVideo(
    val id: String,
    val title: String,
    val channel: String,
    val publishedAt: Long,
    val url: String
)

internal data class TMAlgorithmPlaylist(
    val videos: List<TMAlgorithmVideo>,
    val warnings: List<String>
)

internal class TMAlgorithmService @Inject constructor(
    @param:JobSearchHttpClient private val http: HttpClientWrapper,
    private val preferences: PreferencesWrapper
) {
    fun loadUnwatchedVideos(): TMAlgorithmPlaylist {
        val watched = readWatchedVideoIds()
        val videos = mutableListOf<TMAlgorithmVideo>()
        val configuredChannels = readChannels()
        val warnings = configuredChannels.warnings.toMutableList()

        configuredChannels.channels.forEach { channel ->
            runCatching {
                val reference = channel.idOrHandle.removePrefix("@")
                val feedParameter = if (channel.idOrHandle.startsWith("@")) "user" else "channel_id"
                val encodedReference = URLEncoder.encode(reference, StandardCharsets.UTF_8)
                val request = HttpRequest.newBuilder()
                    .uri(URI.create("https://www.youtube.com/feeds/videos.xml?$feedParameter=$encodedReference"))
                    .timeout(Duration.ofSeconds(20))
                    .header("User-Agent", "TMApp/1.0")
                    .GET()
                    .build()
                val response = http.send(request)
                check(response.statusCode in 200..299) { "YouTube returned HTTP ${response.statusCode}." }
                parseFeed(channel.name, response.body)
            }.onSuccess { videos += it }
                .onFailure { warnings += "${channel.name}: ${it.message ?: "Couldn't load channel feed."}" }
        }

        return TMAlgorithmPlaylist(
            videos = videos.asSequence()
                .filterNot { it.id in watched }
                .distinctBy { it.id }
                .sortedByDescending { it.publishedAt }
                .toList(),
            warnings = warnings
        )
    }

    fun markWatched(videoId: String) {
        preferences.put(WATCHED_VIDEO_IDS_KEY, gson.toJson(readWatchedVideoIds() + videoId))
    }

    fun queueUri(videos: List<TMAlgorithmVideo>): URI? {
        val firstFiveIds = videos.take(5).map { it.id }
        if (firstFiveIds.isEmpty()) return null
        return URI.create("https://www.youtube.com/watch_videos?video_ids=${firstFiveIds.joinToString(",")}")
    }

    fun randomQueueUri(videos: List<TMAlgorithmVideo>): URI? = queueUri(videos.shuffled())

    private fun readWatchedVideoIds(): Set<String> = runCatching {
        gson.fromJson(preferences.get(WATCHED_VIDEO_IDS_KEY, "[]"), Array<String>::class.java)
            ?.toSet().orEmpty()
    }.getOrDefault(emptySet())

    private fun readChannels(): ChannelSettings {
        val settingsPath = Path.of(System.getProperty("user.dir"), CHANNEL_SETTINGS_FILE)
        if (!Files.isRegularFile(settingsPath)) {
            return ChannelSettings(
                emptyList(),
                listOf("Channel settings file not found: $settingsPath")
            )
        }

        val channels = mutableListOf<Channel>()
        val warnings = mutableListOf<String>()
        runCatching { Files.readAllLines(settingsPath) }
            .onFailure { return ChannelSettings(emptyList(), listOf("Couldn't read $CHANNEL_SETTINGS_FILE: ${it.message}")) }
            .getOrThrow()
            .forEachIndexed { index, rawLine ->
                val line = rawLine.trim()
                if (line.isEmpty() || line.startsWith("#")) return@forEachIndexed
                val separator = line.indexOf('|')
                if (separator <= 0 || separator == line.lastIndex) {
                    warnings += "$CHANNEL_SETTINGS_FILE line ${index + 1}: expected Channel Name | YouTube Channel ID or @handle."
                    return@forEachIndexed
                }
                val name = line.substring(0, separator).trim()
                val idOrHandle = line.substring(separator + 1).trim()
                val isChannelId = idOrHandle.matches(Regex("UC[A-Za-z0-9_-]{22}"))
                val isHandle = idOrHandle.matches(Regex("@[A-Za-z0-9._-]{3,30}"))
                if (name.isBlank() || (!isChannelId && !isHandle)) {
                    warnings += "$CHANNEL_SETTINGS_FILE line ${index + 1}: invalid channel name, channel ID, or @handle."
                    return@forEachIndexed
                }
                channels += Channel(name, idOrHandle)
            }
        val distinctChannels = channels.distinctBy { it.idOrHandle }
        if (distinctChannels.isEmpty() && warnings.isEmpty()) {
            warnings += "Add channels to $CHANNEL_SETTINGS_FILE using Channel Name | YouTube Channel ID or @handle."
        }
        return ChannelSettings(distinctChannels, warnings)
    }

    private fun parseFeed(channelName: String, xml: String): List<TMAlgorithmVideo> {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            setFeature("http://xml.org/sax/features/external-general-entities", false)
            setFeature("http://xml.org/sax/features/external-parameter-entities", false)
            setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "")
            setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "")
        }
        val document = factory.newDocumentBuilder().parse(InputSource(StringReader(xml)))
        val entries = document.getElementsByTagNameNS("*", "entry")
        return (0 until entries.length).mapNotNull { index ->
            val entry = entries.item(index) as? Element ?: return@mapNotNull null
            val id = entry.textOf("videoId") ?: return@mapNotNull null
            val title = entry.textOf("title") ?: return@mapNotNull null
            val published = entry.textOf("published")?.let(Instant::parse)?.toEpochMilli()
                ?: return@mapNotNull null
            val links = entry.getElementsByTagNameNS("*", "link")
            val url = (0 until links.length).asSequence()
                .mapNotNull { links.item(it) as? Element }
                .firstOrNull { it.getAttribute("rel") == "alternate" }
                ?.getAttribute("href")
                ?.takeIf { it.isNotBlank() }
                ?: "https://www.youtube.com/watch?v=$id"
            TMAlgorithmVideo(id, title, channelName, published, url)
        }
    }

    private fun Element.textOf(localName: String): String? =
        getElementsByTagNameNS("*", localName).item(0)?.textContent?.trim()?.takeIf { it.isNotBlank() }

    private data class Channel(val name: String, val idOrHandle: String)
    private data class ChannelSettings(val channels: List<Channel>, val warnings: List<String>)

    private companion object {
        const val WATCHED_VIDEO_IDS_KEY = "tmAlgorithmWatchedVideoIds"
        const val CHANNEL_SETTINGS_FILE = "settings.tmalgorithm.txt"
        val gson = com.google.gson.Gson()
    }
}

internal class TMAlgorithmTab @Inject constructor(
    private val algorithm: TMAlgorithmService
) : TaskTab {
    override val title = "TMAlgorithm"
    private var playlist by mutableStateOf<TMAlgorithmPlaylist?>(null)
    private var isLoading by mutableStateOf(false)
    private var loadError by mutableStateOf<String?>(null)

    @Composable
    override fun Content() {
        val scope = rememberCoroutineScope()
        val videos = playlist?.videos.orEmpty()
        LaunchedEffect(this) { refresh() }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("TMAlgorithm", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "Latest uploads from these channels, ordered newest first. TMApp tracks watched status locally; use Watched to remove a video from this queue.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                DisableSelection {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    algorithm.queueUri(videos)?.let { Desktop.getDesktop().browse(it) }
                                }.onFailure { loadError = it.message ?: "Couldn't open the YouTube queue." }
                            },
                            enabled = videos.isNotEmpty()
                        ) { Text("Open queue") }
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    algorithm.randomQueueUri(videos)?.let { Desktop.getDesktop().browse(it) }
                                }.onFailure { loadError = it.message ?: "Couldn't open a random YouTube queue." }
                            },
                            enabled = videos.isNotEmpty()
                        ) { Text("Random 5") }
                        FilledTonalButton(onClick = { scope.launch { refresh() } }, enabled = !isLoading) {
                            Text(if (isLoading) "Loading…" else "Refresh")
                        }
                    }
                }
            }
            if (isLoading) Text("Loading channel videos…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            loadError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            playlist?.warnings?.forEach { warning ->
                Text(warning, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            if (!isLoading && loadError == null && playlist?.warnings.isNullOrEmpty() && playlist != null && videos.isEmpty()) {
                Text("No unwatched videos found.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            videos.forEach { video ->
                VideoCard(video) {
                    algorithm.markWatched(video.id)
                    playlist = playlist?.copy(videos = playlist!!.videos.filterNot { it.id == video.id })
                }
            }
        }
    }

    private suspend fun refresh() {
        isLoading = true
        loadError = null
        runCatching { withContext(Dispatchers.IO) { algorithm.loadUnwatchedVideos() } }
            .onSuccess { playlist = it }
            .onFailure { loadError = it.message ?: "Couldn't load YouTube channel videos." }
        isLoading = false
    }
}

@Composable
private fun VideoCard(video: TMAlgorithmVideo, onWatched: () -> Unit) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SelectionContainer(Modifier.weight(1f)) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(video.title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${video.channel} · ${Instant.ofEpochMilli(video.publishedAt).atZone(ZoneId.systemDefault())
                            .format(DateTimeFormatter.ofPattern("MMM d, yyyy h:mm a"))}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            DisableSelection {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        runCatching { if (Desktop.isDesktopSupported()) Desktop.getDesktop().browse(URI.create(video.url)) }
                    }) { Text("Open") }
                    OutlinedButton(onClick = onWatched) { Text("Watched") }
                }
            }
        }
    }
}
