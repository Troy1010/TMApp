package tmapp.environment

import com.sun.net.httpserver.HttpExchange
import java.net.InetSocketAddress

internal class FakeHttpServerFactory : (InetSocketAddress, Int) -> HttpServerWrapper {
    override fun invoke(address: InetSocketAddress, backlog: Int): HttpServerWrapper = FakeHttpServerWrapper()
}

private class FakeHttpServerWrapper : HttpServerWrapper {
    override val port: Int = 0

    override fun createContext(path: String, handler: (HttpExchange) -> Unit) = Unit

    override fun start() {
        error("The OAuth callback server is unavailable in a fake environment.")
    }

    override fun stop(delaySeconds: Int) = Unit
}
