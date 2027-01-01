package tmapp

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.time.Instant

object TMAppLog {
    private val logFile = Path.of(System.getProperty("user.home"), ".tmapp", "tmapp.log")

    fun writeClientId(clientId: String?) {
        val value = clientId?.takeIf { it.isNotBlank() }?.trim() ?: "<not set>"
        val entry = "${Instant.now()} Startup: TMAPP_GMAIL_CLIENT_ID=$value${System.lineSeparator()}"
        runCatching {
            Files.createDirectories(logFile.parent)
            Files.writeString(
                logFile,
                entry,
                StandardCharsets.UTF_8,
                StandardOpenOption.CREATE,
                StandardOpenOption.APPEND
            )
        }.onFailure {
            System.err.println("TMApp could not write its startup log: ${it.message}")
        }
    }
}