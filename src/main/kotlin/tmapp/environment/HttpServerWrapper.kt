package tmapp.environment

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress

internal interface HttpServerWrapper {
    val port: Int

    fun createContext(path: String, handler: (HttpExchange) -> Unit)
    fun start()
    fun stop(delaySeconds: Int)
}

internal class HttpServerWrapperImpl private constructor(
    private val server: HttpServer
) : HttpServerWrapper {
    override val port: Int get() = server.address.port

    override fun createContext(path: String, handler: (HttpExchange) -> Unit) {
        server.createContext(path) { exchange -> handler(exchange) }
    }

    override fun start() = server.start()
    override fun stop(delaySeconds: Int) = server.stop(delaySeconds)

    companion object {
        fun create(address: InetSocketAddress, backlog: Int): HttpServerWrapper {
            return HttpServerWrapperImpl(HttpServer.create(address, backlog))
        }
    }
}
