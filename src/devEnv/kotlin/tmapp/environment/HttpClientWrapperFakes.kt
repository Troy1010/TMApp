package tmapp.environment

import java.net.http.HttpRequest

internal class FakeHttpClientWrapper(
    private val respond: (HttpRequest) -> HttpResponseWrapper
) : HttpClientWrapper {
    override fun send(request: HttpRequest): HttpResponseWrapper = respond(request)
}

/** Fake HTTP responses used by DevEnvs that exercise GmailService without contacting Google. */
internal object FakeGmailHttpClient {
    fun create(): HttpClientWrapper = FakeHttpClientWrapper(::respond)

    private fun respond(request: HttpRequest): HttpResponseWrapper {
        val responseBody = when (request.uri().path) {
            "/token" -> """{"access_token":"fake-access-token","expires_in":3600}"""
            "/gmail/v1/users/me/profile" -> """{"emailAddress":"fake-inbox@example.test"}"""
            "/calendar/v3/users/me/calendarList" -> """{"items":[{"id":"primary","summary":"Primary","primary":true,"selected":true}]}"""
            "/calendar/v3/calendars/primary/events" -> fakeCalendarEvents()
            "/gmail/v1/users/me/messages" -> """{"messages":[{"id":"fake-message-1","threadId":"fake-thread-1"},{"id":"fake-message-2","threadId":"fake-thread-2"}]}"""
            "/gmail/v1/users/me/threads/fake-thread-1" -> fakeGmailThread(
                id = "fake-message-1",
                sender = "recruiting@demo-mobility.example.test",
                subject = "We received your application",
                snippet = "Thanks for applying. Our recruiting team will review your application."
            )
            "/gmail/v1/users/me/threads/fake-thread-2" -> fakeGmailThread(
                id = "fake-message-2",
                sender = "careers@fake-systems.example.test",
                subject = "Next steps for your application",
                snippet = "We would like to schedule an introductory conversation."
            )
            else -> return HttpResponseWrapper(404, "No fake Gmail response for ${request.uri().path}")
        }
        return HttpResponseWrapper(200, responseBody)
    }

    private fun fakeGmailThread(id: String, sender: String, subject: String, snippet: String): String =
        """{"messages":[{"id":"$id","labelIds":["INBOX"],"internalDate":"${System.currentTimeMillis()}","payload":{"headers":[{"name":"From","value":"$sender"},{"name":"Subject","value":"$subject"}]},"snippet":"$snippet"}]}"""

    private fun fakeCalendarEvents(): String {
        val start = java.time.Instant.now().plusSeconds(60 * 60).toString()
        val end = java.time.Instant.now().plusSeconds(2 * 60 * 60).toString()
        return """{"items":[{"id":"fake-calendar-event","summary":"Sample upcoming event","start":{"dateTime":"$start"},"end":{"dateTime":"$end"}}]}"""
    }
}
