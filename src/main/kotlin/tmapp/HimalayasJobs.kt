package tmapp

import com.google.gson.JsonArray
import com.google.gson.JsonParser
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.time.Instant

data class Job(
    val title: String,
    val company: String,
    val location: String,
    val url: String,
    val level: String
)

/** Searches public listings without sending resume or personal data. */
class HimalayasJobs {
    private val cacheDir = Path.of(System.getProperty("user.home"), ".tmapp")
    private val cache = cacheDir.resolve("himalayas-us.json")
    private val freshness = Duration.ofHours(6).toMillis()

    fun load(): List<Job> {
        val cached = if (Files.exists(cache)) runCatching { Files.readString(cache) }.getOrNull() else null
        val fresh = cached != null && runCatching {
            val age = System.currentTimeMillis() - Files.getLastModifiedTime(cache).toMillis()
            age in 0 until freshness
        }.getOrDefault(false)
        if (fresh) return parse(cached!!)
        val all = JsonArray()
        val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build()
        for (query in listOf("technical support", "quality assurance", "software developer")) {
            val encoded = URLEncoder.encode(query, Charsets.UTF_8)
            val request = HttpRequest.newBuilder(URI.create("https://himalayas.app/jobs/api/search?q=$encoded&country=US"))
                .timeout(Duration.ofSeconds(35)).header("User-Agent", "TMApp/1.0").GET().build()
            val response = client.send(request, HttpResponse.BodyHandlers.ofString())
            check(response.statusCode() == 200) { "Himalayas returned HTTP ${response.statusCode()}" }
            JsonParser.parseString(response.body()).asJsonObject.getAsJsonArray("jobs")
                .forEach { all.add(it) }
        }
        val json = all.toString()
        val jobs = parse(json)
        runCatching {
            Files.createDirectories(cacheDir)
            Files.writeString(cache, json)
        }
        return jobs
    }

    private fun parse(json: String): List<Job> {
        val now = Instant.now().epochSecond
        return JsonParser.parseString(json).asJsonArray.mapNotNull { item ->
            runCatching {
                val obj = item.asJsonObject
                fun field(name: String) = obj.get(name)?.takeUnless { it.isJsonNull }?.asString?.trim().orEmpty()
                fun list(name: String) = obj.getAsJsonArray(name)?.map { it.asString }.orEmpty()
                val expiry = field("expiryDate").toLongOrNull()
                if (expiry != null && expiry <= now) return@runCatching null
                val url = field("applicationLink")
                val uri = URI.create(url)
                if (uri.scheme != "https" || uri.host != "himalayas.app") return@runCatching null
                val locations = list("locationRestrictions")
                if (locations.isNotEmpty() && locations.none { it.equals("United States", true) || it.equals("Worldwide", true) }) return@runCatching null
                if (Regex("quality assurance|\\bqa\\b", RegexOption.IGNORE_CASE).containsMatchIn(field("title")) && !Regex("software|application|technology|digital|web|automation|platform| IT ", RegexOption.IGNORE_CASE).containsMatchIn(field("description") + " " + field("title"))) return@runCatching null
                Job(field("title"), field("companyName"), locations.joinToString(", ").ifBlank { "Worldwide" },
                    url, list("seniority").joinToString(", "))
            }.getOrNull()
        }
    }

    fun select(jobs: List<Job>, filter: String): List<Job> {
        val excluded = Regex("\\b(senior|sr|staff|principal|lead|manager|director|head|vp|architect)\\b", RegexOption.IGNORE_CASE)
        val relevant = Regex("software|developer|android|technical support|tech support|quality assurance|\\bqa\\b", RegexOption.IGNORE_CASE)
        val preferred = Regex("support|quality|\\bqa\\b|junior|associate|entry", RegexOption.IGNORE_CASE)
        return jobs.asSequence()
            .filter { it.title.isNotBlank() && relevant.containsMatchIn(it.title) && !excluded.containsMatchIn(it.title) }
            .filter { filter.isBlank() || it.title.contains(filter.trim(), ignoreCase = true) }
            .sortedWith(compareByDescending<Job> { it.level.contains("Entry-level", true) }
                .thenByDescending { preferred.containsMatchIn(it.title) })
            .distinctBy { it.url.substringBefore('?') }
            .take(3).toList()
    }
}


