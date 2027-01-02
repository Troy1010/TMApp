package tmapp.environment

import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse

internal data class HttpResponseWrapper(
    val statusCode: Int,
    val body: String
)

internal interface HttpClientWrapper {
    fun send(request: HttpRequest): HttpResponseWrapper
}

internal class FakeHttpClientWrapper(
    private val respond: (HttpRequest) -> HttpResponseWrapper
) : HttpClientWrapper {
    override fun send(request: HttpRequest): HttpResponseWrapper = respond(request)
}

internal class HttpClientWrapperImpl(
    private val client: HttpClient
) : HttpClientWrapper {
    override fun send(request: HttpRequest): HttpResponseWrapper {
        val response = client.send(request, HttpResponse.BodyHandlers.ofString())
        return HttpResponseWrapper(response.statusCode(), response.body())
    }
}
