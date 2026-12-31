package tmapp

import com.google.gson.JsonElement
import com.google.gson.JsonParser
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.time.Duration
import java.time.Instant
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors

data class SearchResults(val jobs: List<Job>, val unavailable: List<String>)

enum class JobAvailability { OPEN, CLOSED, UNKNOWN }
data class JobAvailabilityResult(
    val availability: JobAvailability,
    val explanation: String = "",
    val sourceTitle: String = "",
    val sourceUrl: String = ""
)

class JobSearchService {
    private val cacheDir = Path.of(System.getProperty("user.home"), ".tmapp", "job-cache-v2")
    private val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(12))
        .followRedirects(HttpClient.Redirect.NORMAL).build()
    private val availabilityClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(12))
        .followRedirects(HttpClient.Redirect.NORMAL).build()
    private val ttl = Duration.ofHours(6).toMillis()

    private data class Feed(val name: String, val url: String, val kind: String, val company: String = "")

    fun checkAvailability(job: Job): JobAvailabilityResult {
        val apiKey = System.getenv("OPENAI_API_KEY")?.trim().orEmpty()
        if (apiKey.isEmpty()) return JobAvailabilityResult(
            JobAvailability.UNKNOWN,
            "Set OPENAI_API_KEY in your Windows user environment and restart TMApp."
        )

        val uri = runCatching { URI.create(job.url) }.getOrNull()
            ?: return JobAvailabilityResult(JobAvailability.UNKNOWN, "The posting URL is invalid.")
        val host = uri.host?.lowercase().orEmpty()
        if (uri.scheme != "https" || !(host == "himalayas.app" || host == "greenhouse.io" ||
                host.endsWith(".greenhouse.io") || host.endsWith(".lever.co")))
            return JobAvailabilityResult(JobAvailability.UNKNOWN, "The posting source is not supported for this check.")

        return runCatching {
            val input = """
                Check whether this specific job posting is currently open or closed.
                Use web search and inspect the employer's current job page where possible.
                Treat an old search result, cached listing, or a page that cannot be verified as uncertain.
                Return closed only when a reliable current source says the role is closed, expired, or filled.
                Return open only when a reliable current source shows this exact role is accepting applications.
                Give a short explanation and the best source URL you used.

                Job title: ${job.title}
                Company: ${job.company}
                Posting URL: ${job.url}
            """.trimIndent()
            val schema = JsonParser.parseString("""
                {
                  "type":"object",
                  "properties":{
                    "status":{"type":"string","enum":["open","closed","uncertain"]},
                    "explanation":{"type":"string"},
                    "source_title":{"type":"string"},
                    "source_url":{"type":"string"}
                  },
                  "required":["status","explanation","source_title","source_url"],
                  "additionalProperties":false
                }
            """).asJsonObject
            val requestBody = com.google.gson.JsonObject().apply {
                addProperty("model", "gpt-6.3-astra")
                addProperty("input", input)
                add("tools", JsonParser.parseString("""[{"type":"web_search","search_context_size":"low"}]"""))
                add("max_tool_calls", com.google.gson.JsonPrimitive(3))
                add("text", JsonParser.parseString("""
                    {"format":{"type":"json_schema","name":"job_status","strict":true,"schema":${schema}}}
                """))
            }
            val request = HttpRequest.newBuilder(URI.create("https://api.openai.com/v1/responses"))
                .timeout(Duration.ofSeconds(90))
                .header("Authorization", "Bearer $apiKey")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(requestBody.toString())).build()
            var response = availabilityClient.send(request, HttpResponse.BodyHandlers.ofString())
            if (response.statusCode() == 429) {
                val apiError = readApiError(response.body())
                if (apiError.code.orEmpty().contains("rate_limit", true) ||
                    apiError.type.orEmpty().contains("rate_limit", true) ||
                    apiError.message.orEmpty().contains("rate limit", true)) {
                    val retryAfter = retryAfterSeconds(response)
                    val waitSeconds = retryAfter ?: 2L
                    if (waitSeconds in 1..5) {
                        Thread.sleep(waitSeconds * 1000)
                        response = availabilityClient.send(request, HttpResponse.BodyHandlers.ofString())
                    }
                }
            }
            if (response.statusCode() !in 200..299)
                return@runCatching JobAvailabilityResult(
                    JobAvailability.UNKNOWN,
                    describeApiError(response.statusCode(), response.body(), retryAfterSeconds(response))
                )

            val root = JsonParser.parseString(response.body()).asJsonObject
            val text = root.getAsJsonArray("output")?.flatMap { item ->
                val output = item.asJsonObject
                if (output.get("type")?.asString != "message") return@flatMap emptyList()
                output.getAsJsonArray("content")?.mapNotNull { content ->
                    content.asJsonObject.takeIf { it.get("type")?.asString == "output_text" }
                        ?.get("text")?.asString
                }.orEmpty()
            }?.joinToString("\n").orEmpty()
            if (text.isBlank()) return@runCatching JobAvailabilityResult(
                JobAvailability.UNKNOWN,
                "ChatGPT did not return a usable status."
            )

            val result = JsonParser.parseString(text).asJsonObject
            val availability = when (result.get("status")?.asString?.lowercase()) {
                "open" -> JobAvailability.OPEN
                "closed" -> JobAvailability.CLOSED
                else -> JobAvailability.UNKNOWN
            }
            val sourceUrl = result.get("source_url")?.asString.orEmpty()
            val validSourceUrl = runCatching {
                val source = URI.create(sourceUrl)
                source.scheme == "https" && !source.host.isNullOrBlank()
            }.getOrDefault(false)
            JobAvailabilityResult(
                availability,
                result.get("explanation")?.asString.orEmpty(),
                result.get("source_title")?.asString.orEmpty(),
                if (validSourceUrl) sourceUrl else ""
            )
        }.getOrElse { error ->
            JobAvailabilityResult(
                JobAvailability.UNKNOWN,
                error.message?.takeIf { it.isNotBlank() } ?: "ChatGPT could not check the listing."
            )
        }
    }


    private data class ApiError(val code: String?, val type: String?, val message: String?)

    private fun readApiError(body: String): ApiError = runCatching {
        val error = JsonParser.parseString(body).asJsonObject.getAsJsonObject("error")
        ApiError(
            error?.get("code")?.takeUnless { it.isJsonNull }?.asString,
            error?.get("type")?.takeUnless { it.isJsonNull }?.asString,
            error?.get("message")?.takeUnless { it.isJsonNull }?.asString
        )
    }.getOrDefault(ApiError(null, null, null))

    private fun retryAfterSeconds(response: HttpResponse<*>): Long? =
        response.headers().firstValue("Retry-After").orElse(null)?.trim()?.let { value ->
            value.toDoubleOrNull()?.toLong()
                ?: Regex("^([0-9]+(?:\\.[0-9]+)?)\\s*s$", RegexOption.IGNORE_CASE)
                    .matchEntire(value)?.groupValues?.get(1)?.toDoubleOrNull()?.toLong()
        }?.coerceAtLeast(0)

    private fun describeApiError(status: Int, body: String, retryAfter: Long?): String {
        val error = readApiError(body)
        val code = error.code.orEmpty().lowercase()
        val detail = error.message?.trim()?.takeIf { it.isNotEmpty() }
        if (status == 429 && (code.contains("quota") || code.contains("billing") ||
                code.contains("spend_limit") || code.contains("usage_limit"))) {
            return "The OpenAI API project is out of quota or has reached its spending limit. Check API billing and project limits. ChatGPT subscriptions do not include API usage."
        }
        if (status == 429) {
            val wait = retryAfter?.let { " Try again in about $it seconds." }.orEmpty()
            return "The OpenAI API rate limit was reached. Wait briefly, then use Check status again.$wait" +
                detail?.let { " ($it)" }.orEmpty()
        }
        if (status == 401) return "The OpenAI API rejected the key. Check OPENAI_API_KEY and restart TMApp."
        if (status == 403) return "The OpenAI API key or project does not have access to this request." +
            detail?.let { " $it" }.orEmpty()
        return "OpenAI API request failed (HTTP $status)" +
            error.code?.let { " · $it" }.orEmpty() +
            detail?.let { " · $it" }.orEmpty()
    }
    fun load(): SearchResults {
        val searches = listOf("Android developer", "Kotlin engineer", "Java developer", "C# .NET developer",
            "full stack developer", "application support engineer", "technical support engineer",
            "QA automation engineer", "implementation engineer", "solutions engineer")
        val feeds = searches.map { query ->
            val q = URLEncoder.encode(query, Charsets.UTF_8)
            Feed("Himalayas: $query", "https://himalayas.app/jobs/api/search?q=$q&country=US&ai_training=hide", "himalayas")
        } + listOf("impiricus", "yugabyte", "relativity", "sproutsocial", "project44", "enova", "braze", "adyen").map {
            Feed("Greenhouse: $it", "https://boards-api.greenhouse.io/v1/boards/$it/jobs?content=true", "greenhouse", it)
        } + listOf("PacerPro", "activecampaign").map {
            Feed("Lever: $it", "https://api.lever.co/v0/postings/$it?mode=json", "lever", it)
        }
        val executor = Executors.newFixedThreadPool(5)
        try {
            val tasks = feeds.map { feed ->
                CompletableFuture.supplyAsync({
                    runCatching { read(feed.url).let { parse(feed, it) } }
                        .fold({ feed.name to it }, { feed.name to null })
                }, executor)
            }
            val results = tasks.map { it.join() }
            check(results.any { it.second != null }) { "All job sources are unavailable" }
            return SearchResults(results.flatMap { it.second.orEmpty() },
                results.filter { it.second == null }.map { it.first })
        } finally {
            executor.shutdown()
        }
    }

    private fun read(url: String): String {
        val key = MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
            .joinToString("") { "%02x".format(it) }
        val file = cacheDir.resolve("$key.json")
        val cached = runCatching {
            val age = System.currentTimeMillis() - Files.getLastModifiedTime(file).toMillis()
            if (age in 0 until ttl) Files.readString(file) else null
        }.getOrNull()
        if (cached != null) return cached
        val request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(25))
            .header("User-Agent", "TMApp/1.0").GET().build()
        val response = client.send(request, HttpResponse.BodyHandlers.ofString())
        check(response.statusCode() == 200) { "HTTP ${response.statusCode()}" }
        val body = response.body()
        // Validate before caching an error page.
        JsonParser.parseString(body)
        runCatching {
            Files.createDirectories(cacheDir)
            Files.writeString(file, body)
        }
        return body
    }

    private fun parse(feed: Feed, json: String): List<Job> {
        val root = JsonParser.parseString(json)
        val entries = when (feed.kind) {
            "lever" -> root.asJsonArray
            else -> root.asJsonObject.getAsJsonArray("jobs")
        }
        return entries.mapNotNull { entry ->
            runCatching {
                val obj = entry.asJsonObject
                fun field(name: String) = obj.get(name)?.takeUnless { it.isJsonNull }?.asString?.trim().orEmpty()
                fun nested(name: String, child: String): String =
                    obj.getAsJsonObject(name)?.get(child)?.takeUnless { it.isJsonNull }?.asString.orEmpty()
                val expiry = if (feed.kind == "himalayas") field("expiryDate").toLongOrNull() else null
                if (expiry != null && expiry <= Instant.now().epochSecond) return@runCatching null

                val title: String
                val company: String
                val location: String
                val url: String
                val description: String
                val employment: String
                val level: String
                val salary: String
                val maxPay: Int?
                when (feed.kind) {
                    "himalayas" -> {
                        title = field("title")
                        company = field("companyName")
                        val places = obj.getAsJsonArray("locationRestrictions")?.map { it.asString }.orEmpty()
                        if (places.isNotEmpty() && places.none { it.equals("United States", true) || it.equals("Worldwide", true) })
                            return@runCatching null
                        location = places.joinToString(", ").ifBlank { "Worldwide" }
                        url = field("applicationLink")
                        description = plain(field("description"))
                        employment = field("employmentType")
                        level = obj.getAsJsonArray("seniority")?.joinToString(", ") { it.asString }.orEmpty()
                        val min = field("minSalary").toIntOrNull()
                        val max = field("maxSalary").toIntOrNull()
                        val period = field("salaryPeriod")
                        val currency = field("salaryCurrency")
                        salary = formatPay(min, max, currency, period)
                        maxPay = if (period.equals("annual", true) && (currency == "USD" || currency.isBlank())) max else null
                    }
                    "greenhouse" -> {
                        title = field("title")
                        company = feed.company.replaceFirstChar { it.uppercase() }
                        location = nested("location", "name")
                        url = field("absolute_url")
                        description = plain(field("content"))
                        employment = ""
                        level = ""
                        val pay = salaryFromText(description)
                        salary = pay?.first ?: ""
                        maxPay = pay?.second
                    }
                    else -> {
                        title = field("text")
                        company = feed.company
                        location = nested("categories", "location")
                        url = field("hostedUrl")
                        description = plain(field("descriptionPlain") + " " + field("description"))
                        employment = nested("categories", "commitment")
                        level = ""
                        val min = obj.getAsJsonObject("salaryRange")?.get("min")?.takeUnless { it.isJsonNull }?.asInt
                        val max = obj.getAsJsonObject("salaryRange")?.get("max")?.takeUnless { it.isJsonNull }?.asInt
                        val currency = nested("salaryRange", "currency")
                        val period = nested("salaryRange", "interval")
                        salary = formatPay(min, max, currency, period)
                        maxPay = if (currency == "USD" && period.contains("year", true)) max else null
                    }
                }
                val uri = URI.create(url)
                val host = uri.host?.lowercase().orEmpty()
                if (uri.scheme != "https" || !(host == "himalayas.app" || host == "greenhouse.io" ||
                    host.endsWith(".greenhouse.io") || host.endsWith(".lever.co"))) return@runCatching null
                val arrangement = if (feed.kind == "himalayas") "Remote" else arrangement(location,
                    if (feed.kind == "lever") field("workplaceType") else "")
                    ?: return@runCatching null
                val displayLocation = if (feed.kind == "himalayas") {
                    if (location.length > 100) "US eligible" else location
                } else location
                Job(title, company, displayLocation, url, feed.kind.replaceFirstChar { it.uppercase() },
                    arrangement, employment, salary, description.take(40000), level, maxPay)
            }.getOrNull()
        }
    }

    private fun arrangement(location: String, workplace: String): String? {
        val local = Regex("\\b(Buffalo Grove|Deerfield|Lincolnshire|Schaumburg|Northbrook|Arlington Heights|Vernon Hills|Lake Forest|Waukegan|Chicago|Bannockburn|Riverwoods|Rosemont)\\b", RegexOption.IGNORE_CASE)
        val remote = location.contains("remote", true) || workplace.equals("remote", true)
        val us = Regex("united states|\\bUS(A)?\\b|\\bU\\.S\\.|north america|americas|worldwide", RegexOption.IGNORE_CASE)
        val foreign = Regex("canada|united kingdom|europe|india|australia|germany|brazil|latam|latin america", RegexOption.IGNORE_CASE)
        if (remote) {
            if (foreign.containsMatchIn(location) && !us.containsMatchIn(location)) return null
            return if (us.containsMatchIn(location)) "Remote" else "Remote · verify eligibility"
        }
        return if (local.containsMatchIn(location)) "Local · verify arrangement" else null
    }

    private fun plain(html: String): String = html
        .replace("&lt;", "<", true).replace("&gt;", ">", true).replace("&amp;", "&", true)
        .replace("&nbsp;", " ", true).replace("&#39;", "'").replace("&quot;", 34.toChar().toString())
        .replace(Regex("<[^>]*>"), " ").replace(Regex("\\s+"), " ").trim()

    private fun formatPay(min: Int?, max: Int?, currency: String, period: String): String {
        if (min == null && max == null) return ""
        val unit = when {
            period.contains("hour", true) -> "/hr"
            period.contains("year", true) || period.equals("annual", true) -> "/yr"
            else -> if (period.isBlank()) "" else " ($period)"
        }
        val amounts = listOfNotNull(min, max).distinct().joinToString("–") { "%,d".format(it) }
        return "${currency.ifBlank { "USD" }} $amounts$unit"
    }

    private fun salaryFromText(text: String): Pair<String, Int>? {
        val match = Regex("\\$([0-9]{2,3},[0-9]{3})\\s*(?:-|–|—|to)\\s*\\$([0-9]{2,3},[0-9]{3})", RegexOption.IGNORE_CASE)
            .find(text) ?: return null
        val max = match.groupValues[2].replace(",", "").toIntOrNull() ?: return null
        return "${match.value} · verify pay period" to max
    }
}


