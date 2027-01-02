package tmapp

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.awt.Desktop
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.prefs.Preferences
import tmapp.environment.HttpClientWrapper
import tmapp.environment.HttpClientWrapperImpl
import tmapp.environment.HttpServerWrapper
import tmapp.environment.HttpServerWrapperImpl
import tmapp.environment.PreferencesWrapper
import tmapp.environment.PreferencesWrapperImpl

data class JobEmailResponse(
    val messageId: String,
    val threadId: String,
    val job: Job,
    val sender: String,
    val subject: String,
    val receivedAt: Long,
    val snippet: String
)

/** Gmail integration is read-only and uses a local installed-app OAuth flow. */
class GmailService internal constructor(
    private val client: HttpClientWrapper,
    private val preferences: PreferencesWrapper,
    clientIdOverride: String? = null,
    private val httpServerFactory: (InetSocketAddress, Int) -> HttpServerWrapper = HttpServerWrapperImpl::create
) {
    constructor() : this(
        HttpClientWrapperImpl(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build()),
        PreferencesWrapperImpl(Preferences.userNodeForPackage(GmailService::class.java))
    )

    @Volatile private var accessToken: String? = null
    @Volatile private var accessTokenExpiresAt = 0L

    private val gmailSettings = if (clientIdOverride == null) readGmailSettings() else emptyMap()
    private val clientIdFromFile: String? = clientIdOverride?.trim()?.takeIf { it.isNotEmpty() }
        ?: gmailSettings[GMAIL_CLIENT_ID_KEY]?.trim()?.takeIf { it.isNotEmpty() }
    val hasClientId: Boolean get() = clientIdFromFile != null
    private val clientSecret: String? = gmailSettings[GMAIL_CLIENT_SECRET_KEY]?.trim()?.takeIf { it.isNotEmpty() }

    private fun readGmailSettings(): Map<String, String> = runCatching {
        val envFile = Path.of(System.getProperty("user.dir"), GMAIL_ENV_FILE)
        Files.readAllLines(envFile, StandardCharsets.UTF_8).mapNotNull { rawLine ->
            val line = rawLine.trim()
            val separator = line.indexOf('=')
            if (line.isEmpty() || line.startsWith("#") || separator <= 0) null
            else {
                val key = line.substring(0, separator).trim()
                val value = line.substring(separator + 1).trim()
                    .removeSurrounding("\"")
                    .removeSurrounding("'")
                key to value
            }
        }.toMap()
    }.getOrDefault(emptyMap())
    val isConnected: Boolean get() = !preferences.get(GMAIL_REFRESH_TOKEN_KEY, null).isNullOrBlank()

    fun disconnect() {
        preferences.remove(GMAIL_REFRESH_TOKEN_KEY)
        accessToken = null
        accessTokenExpiresAt = 0L
    }

    fun connect() {
        val clientId = clientIdFromFile
            ?: error("Add TMAPP_GMAIL_CLIENT_ID to gmail-client-secret.env, then restart TMApp.")
        require(clientId.trim().endsWith(".apps.googleusercontent.com")) {
            "Enter a Google Desktop app OAuth client ID."
        }
        val verifier = randomUrlSafe(64)
        val challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(
            MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(StandardCharsets.US_ASCII))
        )
        val state = randomUrlSafe(32)
        val server = httpServerFactory(
            InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0),
            0
        )
        try {
            val redirectUri = "http://127.0.0.1:${server.port}/oauth2callback"
            val codeResult = CompletableFuture<String>()
            server.createContext("/oauth2callback") { exchange ->
                val params = parseQuery(exchange.requestURI.rawQuery.orEmpty())
                val code = params["code"]
                val error = params["error"]
                val response = if (code != null && params["state"] == state) {
                    codeResult.complete(code)
                    "TMApp is connected to Gmail. You can return to the app."
                } else {
                    codeResult.completeExceptionally(IllegalStateException(error ?: "Google sign-in could not be verified."))
                    "TMApp could not complete Gmail sign-in. You can return to the app."
                }
                val bytes = "<html><body><p>$response</p></body></html>".toByteArray(StandardCharsets.UTF_8)
                exchange.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
                exchange.sendResponseHeaders(200, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            }
            server.start()
            val params = linkedMapOf(
                "client_id" to clientId.trim(),
                "redirect_uri" to redirectUri,
                "response_type" to "code",
                "scope" to GMAIL_READONLY_SCOPE,
                "access_type" to "offline",
                "prompt" to "consent",
                "state" to state,
                "code_challenge" to challenge,
                "code_challenge_method" to "S256"
            )
            val authorizationUri = URI.create("https://accounts.google.com/o/oauth2/v2/auth?${formEncode(params)}")
            Desktop.getDesktop().browse(authorizationUri)
            val code = codeResult.get(5, TimeUnit.MINUTES)
            val tokenParams = mutableMapOf(
                "client_id" to clientId.trim(),
                "code" to code,
                "code_verifier" to verifier,
                "redirect_uri" to redirectUri,
                "grant_type" to "authorization_code"
            )
            clientSecret?.let { tokenParams["client_secret"] = it }
            val tokenResponse = postForm(TOKEN_ENDPOINT, tokenParams)
            val root = JsonParser.parseString(tokenResponse).asJsonObject
            val refresh = root.get("refresh_token")?.takeUnless { it.isJsonNull }?.asString
                ?: error("Google didn't return a refresh token. Try connecting again and accept read-only access.")
            preferences.put(GMAIL_REFRESH_TOKEN_KEY, refresh)
            saveAccessToken(root)
        } finally {
            server.stop(0)
        }
    }

    fun findReplies(appliedListings: List<AppliedListing>): List<JobEmailResponse> {
        require(isConnected) { "Connect Gmail before scanning for job replies." }
        if (appliedListings.isEmpty()) return emptyList()
        val responses = mutableListOf<JobEmailResponse>()
        val seenMessages = mutableSetOf<String>()
        appliedListings.forEach { listing ->
            val terms = listOf(listing.job.company, listing.job.title)
                .map(String::trim).filter { it.length >= 3 }.distinct()
            if (terms.isEmpty()) return@forEach
            val appliedDate = Instant.ofEpochMilli(listing.appliedAt).atZone(ZoneId.systemDefault()).toLocalDate()
            val afterDate = appliedDate.minusDays(1).format(DateTimeFormatter.ofPattern("yyyy/MM/dd"))
            val alternatives = terms.joinToString(" ") { "\"${it.replace("\"", "\\\"")}\"" }
            val query = "after:$afterDate -in:sent {$alternatives}"
            val listed = JsonParser.parseString(apiGet(
                "/gmail/v1/users/me/messages",
                mapOf("q" to query, "maxResults" to "10")
            )).asJsonObject.getAsJsonArray("messages") ?: return@forEach

            listed.forEach { messageRef ->
                val threadId = messageRef.asJsonObject.get("threadId")?.asString ?: return@forEach
                val thread = JsonParser.parseString(apiGet("/gmail/v1/users/me/threads/$threadId", mapOf("format" to "full"))).asJsonObject
                thread.getAsJsonArray("messages")?.forEach messageLoop@{ messageElement ->
                    val message = messageElement.asJsonObject
                    val messageId = message.get("id")?.asString ?: return@messageLoop
                    if (messageId in seenMessages) return@messageLoop
                    val labels = message.getAsJsonArray("labelIds")?.map { it.asString }.orEmpty()
                    if ("SENT" in labels || "DRAFT" in labels) return@messageLoop
                    val receivedAt = message.get("internalDate")?.asString?.toLongOrNull() ?: return@messageLoop
                    if (receivedAt < listing.appliedAt) return@messageLoop
                    val headers = message.getAsJsonObject("payload")?.getAsJsonArray("headers")
                    fun header(name: String): String = headers?.firstOrNull {
                        it.asJsonObject.get("name")?.asString.equals(name, ignoreCase = true)
                    }?.asJsonObject?.get("value")?.asString.orEmpty()
                    val sender = header("From")
                    val subject = header("Subject").ifBlank { "(no subject)" }
                    val snippet = message.get("snippet")?.asString.orEmpty()
                    if (sender.isBlank()) return@messageLoop
                    seenMessages += messageId
                    responses += JobEmailResponse(messageId, threadId, listing.job, sender, subject, receivedAt, snippet)
                }
            }
        }
        return responses.sortedByDescending { it.receivedAt }
    }

    private fun apiGet(path: String, query: Map<String, String>): String {
        val queryString = formEncode(query)
        val uri = URI.create("https://gmail.googleapis.com$path?$queryString")
        var response = client.send(
            HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(30))
                .header("Authorization", "Bearer ${validAccessToken()}").GET().build()
        )
        if (response.statusCode == 401) {
            accessToken = null
            response = client.send(
                HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(30))
                    .header("Authorization", "Bearer ${validAccessToken()}").GET().build()
            )
        }
        check(response.statusCode in 200..299) { "Gmail API returned ${response.statusCode}: ${response.body.take(400)}" }
        return response.body
    }

    @Synchronized
    private fun validAccessToken(): String {
        val cached = accessToken
        if (!cached.isNullOrBlank() && System.currentTimeMillis() < accessTokenExpiresAt - 60_000) return cached
        val refresh = preferences.get(GMAIL_REFRESH_TOKEN_KEY, null) ?: error("Gmail is not connected.")
        val refreshParams = mutableMapOf(
            "client_id" to (clientIdFromFile ?: error("Add TMAPP_GMAIL_CLIENT_ID to gmail-client-secret.env, then restart TMApp.")),
            "refresh_token" to refresh,
            "grant_type" to "refresh_token"
        )
        clientSecret?.let { refreshParams["client_secret"] = it }
        val body = postForm(TOKEN_ENDPOINT, refreshParams)
        saveAccessToken(JsonParser.parseString(body).asJsonObject)
        return accessToken ?: error("Google didn't return an access token.")
    }

    private fun saveAccessToken(root: JsonObject) {
        accessToken = root.get("access_token")?.asString ?: error("Google didn't return an access token.")
        val seconds = root.get("expires_in")?.asLong ?: 3600L
        accessTokenExpiresAt = System.currentTimeMillis() + seconds * 1000
    }

    private fun postForm(url: String, values: Map<String, String>): String {
        val request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30))
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(formEncode(values))).build()
        val response = client.send(request)
        check(response.statusCode in 200..299) { "Google OAuth returned ${response.statusCode}: ${response.body.take(400)}" }
        return response.body
    }

    private fun randomUrlSafe(length: Int): String {
        val bytes = ByteArray(length)
        SecureRandom().nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes).take(length)
    }

    private fun parseQuery(query: String): Map<String, String> = query.split('&').mapNotNull { part ->
        val pair = part.split('=', limit = 2)
        if (pair.size != 2) null else URLDecoder.decode(pair[0], StandardCharsets.UTF_8) to
            URLDecoder.decode(pair[1], StandardCharsets.UTF_8)
    }.toMap()

    private fun formEncode(values: Map<String, String>): String = values.entries.joinToString("&") {
        "${encode(it.key)}=${encode(it.value)}"
    }

    private fun encode(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8)

    companion object {
        private const val GMAIL_CLIENT_ID_KEY = "TMAPP_GMAIL_CLIENT_ID"
        private const val GMAIL_CLIENT_SECRET_KEY = "TMAPP_GMAIL_CLIENT_SECRET"
        private const val GMAIL_ENV_FILE = "gmail-client-secret.env"
        private const val GMAIL_READONLY_SCOPE = "https://www.googleapis.com/auth/gmail.readonly"
        private const val TOKEN_ENDPOINT = "https://oauth2.googleapis.com/token"
    }
}

internal const val GMAIL_REFRESH_TOKEN_KEY = "gmailRefreshToken"
