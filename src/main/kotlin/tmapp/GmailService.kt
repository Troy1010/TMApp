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
    val accountEmail: String,
    val job: Job,
    val sender: String,
    val subject: String,
    val receivedAt: Long,
    val snippet: String
)

data class GmailReplyScan(
    val responses: List<JobEmailResponse>,
    val warnings: List<String>
)

/** Gmail integration is read-only and uses a local installed-app OAuth flow. */
class GmailService internal constructor(
    private val client: HttpClientWrapper,
    private val preferences: PreferencesWrapper,
    private val httpServerFactory: (InetSocketAddress, Int) -> HttpServerWrapper = HttpServerWrapperImpl::create
) {
    constructor() : this(
        HttpClientWrapperImpl(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build()),
        PreferencesWrapperImpl(Preferences.userNodeForPackage(GmailService::class.java))
    )

    private data class CachedAccessToken(val value: String, val expiresAt: Long)
    private val accessTokens = mutableMapOf<String, CachedAccessToken>()

    private val gmailSettings = readGmailSettings()
    private val clientIdFromFile: String? = gmailSettings[GMAIL_CLIENT_ID_KEY]?.trim()?.takeIf { it.isNotEmpty() }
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
    val connectedAccounts: List<String>
        get() = readConnectedAccountEmails() + if (!preferences.get(GMAIL_REFRESH_TOKEN_KEY, null).isNullOrBlank()) {
            listOf(LEGACY_GMAIL_ACCOUNT)
        } else emptyList()
    val calendarAuthorizedAccounts: List<String>
        get() = readEmailList(GMAIL_CALENDAR_AUTHORIZED_ACCOUNT_EMAILS_KEY)
    val isConnected: Boolean get() = connectedAccounts.isNotEmpty()

    fun disconnect(accountEmail: String) {
        if (accountEmail == LEGACY_GMAIL_ACCOUNT) {
            preferences.remove(GMAIL_REFRESH_TOKEN_KEY)
            return
        }
        preferences.remove(gmailRefreshTokenPreferenceKey(accountEmail))
        writeConnectedAccountEmails(readConnectedAccountEmails().filterNot { it.equals(accountEmail, ignoreCase = true) })
        writeCalendarAuthorizedAccounts(calendarAuthorizedAccounts.filterNot { it.equals(accountEmail, ignoreCase = true) })
    }

    fun connect(expectedAccountEmail: String? = null): String {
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
                "scope" to GOOGLE_READONLY_SCOPES,
                "access_type" to "offline",
                "prompt" to "consent select_account",
                "state" to state,
                "code_challenge" to challenge,
                "code_challenge_method" to "S256"
            )
            expectedAccountEmail?.let { params["login_hint"] = it }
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
            saveAccessToken(refresh, root)
            val accountEmail = fetchAccountEmail(refresh)
            if (expectedAccountEmail != null && !expectedAccountEmail.equals(accountEmail, ignoreCase = true)) {
                error("Google signed in as $accountEmail. Select $expectedAccountEmail to authorize that calendar.")
            }
            saveAccountRefreshToken(accountEmail, refresh)
            val grantedScopes = root.get("scope")?.asString?.split(' ')?.toSet()
            if (grantedScopes == null || CALENDAR_READONLY_SCOPE in grantedScopes) {
                writeCalendarAuthorizedAccounts(calendarAuthorizedAccounts + accountEmail)
            }
            return accountEmail
        } finally {
            server.stop(0)
        }
    }

    fun findReplies(appliedListings: List<AppliedListing>): GmailReplyScan {
        require(isConnected) { "Connect Gmail before scanning for job replies." }
        val responses = mutableListOf<JobEmailResponse>()
        val seenMessages = mutableSetOf<String>()
        val warnings = mutableListOf<String>()
        val storedAccounts = readStoredAccounts()
        if (storedAccounts.isEmpty()) error("No connected Gmail account tokens were found.")
        var legacyAccountMigrated = false
        storedAccounts.forEach { (storedEmail, refreshToken) ->
            try {
                val accountEmail = if (storedEmail == LEGACY_GMAIL_ACCOUNT) {
                    fetchAccountEmail(refreshToken).also {
                        saveAccountRefreshToken(it, refreshToken)
                        legacyAccountMigrated = true
                    }
                } else storedEmail
                findRepliesForAccount(accountEmail, refreshToken, appliedListings, seenMessages, responses)
            } catch (e: Exception) {
                warnings += "Could not check $storedEmail: ${e.message ?: "Gmail check failed."}"
            }
        }
        if (legacyAccountMigrated) preferences.remove(GMAIL_REFRESH_TOKEN_KEY)
        if (warnings.size == storedAccounts.size) error(warnings.joinToString("\n"))
        return GmailReplyScan(responses.sortedByDescending { it.receivedAt }, warnings)
    }

    private fun findRepliesForAccount(
        accountEmail: String,
        refreshToken: String,
        appliedListings: List<AppliedListing>,
        seenMessages: MutableSet<String>,
        responses: MutableList<JobEmailResponse>
    ) {
        appliedListings.forEach { listing ->
            val terms = listOf(listing.job.company, listing.job.title)
                .map(String::trim).filter { it.length >= 3 }.distinct()
            if (terms.isEmpty()) return@forEach
            val appliedDate = Instant.ofEpochMilli(listing.appliedAt).atZone(ZoneId.systemDefault()).toLocalDate()
            val afterDate = appliedDate.minusDays(1).format(DateTimeFormatter.ofPattern("yyyy/MM/dd"))
            val alternatives = terms.joinToString(" ") { "\"${it.replace("\"", "\\\"")}\"" }
            val query = "after:$afterDate -in:sent {$alternatives}"
            val listed = JsonParser.parseString(apiGet(refreshToken,
                "/gmail/v1/users/me/messages",
                mapOf("q" to query, "maxResults" to "10")
            )).asJsonObject.getAsJsonArray("messages") ?: return@forEach

            listed.forEach { messageRef ->
                val threadId = messageRef.asJsonObject.get("threadId")?.asString ?: return@forEach
                val thread = JsonParser.parseString(apiGet(refreshToken, "/gmail/v1/users/me/threads/$threadId", mapOf("format" to "full"))).asJsonObject
                thread.getAsJsonArray("messages")?.forEach messageLoop@{ messageElement ->
                    val message = messageElement.asJsonObject
                    val messageId = message.get("id")?.asString ?: return@messageLoop
                    val accountMessageId = "$accountEmail:$messageId"
                    if (accountMessageId in seenMessages) return@messageLoop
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
                    seenMessages += accountMessageId
                    responses += JobEmailResponse(messageId, threadId, accountEmail, listing.job, sender, subject, receivedAt, snippet)
                }
            }
        }
    }

    private fun apiGet(
        refreshToken: String,
        path: String,
        query: Map<String, String>,
        host: String = "gmail.googleapis.com"
    ): String {
        val queryString = query.takeIf { it.isNotEmpty() }?.let { "?${formEncode(it)}" }.orEmpty()
        val uri = URI.create("https://$host$path$queryString")
        var response = client.send(
            HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(30))
                .header("Authorization", "Bearer ${validAccessToken(refreshToken)}").GET().build()
        )
        if (response.statusCode == 401) {
            accessTokens.remove(refreshToken)
            response = client.send(
                HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(30))
                    .header("Authorization", "Bearer ${validAccessToken(refreshToken)}").GET().build()
            )
        }
        check(response.statusCode in 200..299) { "Google API returned ${response.statusCode}: ${response.body.take(400)}" }
        return response.body
    }

    internal fun fetchCalendarListJson(accountEmail: String): String {
        require(calendarAuthorizedAccounts.any { it.equals(accountEmail, ignoreCase = true) }) {
            "Calendar access hasn't been authorized for $accountEmail."
        }
        val refreshToken = preferences.get(gmailRefreshTokenPreferenceKey(accountEmail), null)
            ?: error("No Gmail connection found for $accountEmail.")
        return apiGet(refreshToken, "/calendar/v3/users/me/calendarList", emptyMap(), host = "www.googleapis.com")
    }

    internal fun fetchCalendarEventsJson(accountEmail: String, calendarId: String, query: Map<String, String>): String {
        require(calendarAuthorizedAccounts.any { it.equals(accountEmail, ignoreCase = true) }) {
            "Calendar access hasn't been authorized for $accountEmail."
        }
        val refreshToken = preferences.get(gmailRefreshTokenPreferenceKey(accountEmail), null)
            ?: error("No Gmail connection found for $accountEmail.")
        val encodedCalendarId = URLEncoder.encode(calendarId, StandardCharsets.UTF_8).replace("+", "%20")
        return apiGet(
            refreshToken,
            "/calendar/v3/calendars/$encodedCalendarId/events",
            query,
            host = "www.googleapis.com"
        )
    }

    @Synchronized
    private fun validAccessToken(refresh: String): String {
        val cached = accessTokens[refresh]
        if (cached != null && System.currentTimeMillis() < cached.expiresAt - 60_000) return cached.value
        val refreshParams = mutableMapOf(
            "client_id" to (clientIdFromFile ?: error("Add TMAPP_GMAIL_CLIENT_ID to gmail-client-secret.env, then restart TMApp.")),
            "refresh_token" to refresh,
            "grant_type" to "refresh_token"
        )
        clientSecret?.let { refreshParams["client_secret"] = it }
        val body = postForm(TOKEN_ENDPOINT, refreshParams)
        saveAccessToken(refresh, JsonParser.parseString(body).asJsonObject)
        return accessTokens[refresh]?.value ?: error("Google didn't return an access token.")
    }

    private fun saveAccessToken(refresh: String, root: JsonObject) {
        val token = root.get("access_token")?.asString ?: error("Google didn't return an access token.")
        val seconds = root.get("expires_in")?.asLong ?: 3600L
        accessTokens[refresh] = CachedAccessToken(token, System.currentTimeMillis() + seconds * 1000)
    }

    private fun fetchAccountEmail(refreshToken: String): String =
        JsonParser.parseString(apiGet(refreshToken, "/gmail/v1/users/me/profile", emptyMap()))
            .asJsonObject.get("emailAddress")?.asString?.trim()?.takeIf { it.isNotEmpty() }
            ?: error("Google didn't return the connected Gmail address.")

    private fun readStoredAccounts(): List<Pair<String, String>> {
        val emails = readConnectedAccountEmails()
        val accounts = emails.mapNotNull { email ->
            preferences.get(gmailRefreshTokenPreferenceKey(email), null)?.let { email to it }
        }.toMutableList()
        val legacyToken = preferences.get(GMAIL_REFRESH_TOKEN_KEY, null)
        if (!legacyToken.isNullOrBlank()) accounts += LEGACY_GMAIL_ACCOUNT to legacyToken
        return accounts
    }

    private fun readConnectedAccountEmails(): List<String> = runCatching {
        readEmailList(GMAIL_ACCOUNT_EMAILS_KEY)
    }.getOrDefault(emptyList())

    private fun readEmailList(key: String): List<String> = runCatching {
        val raw = preferences.get(key, null) ?: return@runCatching emptyList()
        JsonParser.parseString(raw).asJsonArray.mapNotNull { it.asString?.trim()?.takeIf(String::isNotEmpty) }
    }.getOrDefault(emptyList())

    private fun writeConnectedAccountEmails(emails: List<String>) {
        writeEmailList(GMAIL_ACCOUNT_EMAILS_KEY, emails)
    }

    private fun writeCalendarAuthorizedAccounts(emails: List<String>) =
        writeEmailList(GMAIL_CALENDAR_AUTHORIZED_ACCOUNT_EMAILS_KEY, emails)

    private fun writeEmailList(key: String, emails: List<String>) {
        val uniqueEmails = emails.distinctBy { it.lowercase() }
        if (uniqueEmails.isEmpty()) preferences.remove(key)
        else preferences.put(key, com.google.gson.Gson().toJson(uniqueEmails))
    }

    private fun saveAccountRefreshToken(email: String, refreshToken: String) {
        val emails = readConnectedAccountEmails().filterNot { it.equals(email, ignoreCase = true) } + email
        preferences.put(gmailRefreshTokenPreferenceKey(email), refreshToken)
        writeConnectedAccountEmails(emails)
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
        private const val CALENDAR_READONLY_SCOPE = "https://www.googleapis.com/auth/calendar.readonly"
        private const val GOOGLE_READONLY_SCOPES = "$GMAIL_READONLY_SCOPE $CALENDAR_READONLY_SCOPE"
        private const val TOKEN_ENDPOINT = "https://oauth2.googleapis.com/token"
    }
}

internal const val GMAIL_REFRESH_TOKEN_KEY = "gmailRefreshToken"
internal const val GMAIL_ACCOUNT_EMAILS_KEY = "gmailAccountEmails"
internal const val GMAIL_CALENDAR_AUTHORIZED_ACCOUNT_EMAILS_KEY = "gmailCalendarAuthorizedAccounts"
internal const val LEGACY_GMAIL_ACCOUNT = "Previously connected Gmail account"

internal fun gmailRefreshTokenPreferenceKey(email: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(email.trim().lowercase().toByteArray(StandardCharsets.UTF_8))
    return "gmailToken_${digest.joinToString("") { "%02x".format(it) }}"
}
