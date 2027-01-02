package tmapp.environment

import kotlinx.coroutines.delay
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.concurrent.TimeUnit

internal interface RoverNotificationService {
    suspend fun checkUnreadNotifications(): Int
}

/** Opens the installed Rover Chrome app, reads its unread count, then closes the Rover window. */
class RoverAppService : RoverNotificationService {
    override suspend fun checkUnreadNotifications(): Int {
        check(System.getProperty("os.name").startsWith("Windows", ignoreCase = true)) {
            "Rover notification checks are available on Windows."
        }

        launchInstalledRoverApp()
        val script = extractAccessibilityScript()
        try {
            val process = ProcessBuilder(
                "powershell.exe", "-WindowStyle", "Hidden", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass",
                "-File", script.toString()
            ).redirectErrorStream(true).start()
            if (!process.waitFor(50, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                error("Timed out while reading the Rover app.")
            }
            val output = process.inputStream.bufferedReader().use { it.readText() }
            Regex("ROVER_UNREAD_COUNT=(\\d+)").find(output)?.let { return it.groupValues[1].toInt() }
            val detail = Regex("ROVER_CHECK_ERROR=(.*)").find(output)?.groupValues?.get(1)
            error(detail ?: "Couldn't read the Rover notification count from its Chrome app window.")
        } finally {
            Files.deleteIfExists(script)
        }
    }

    private fun launchInstalledRoverApp() {
        val roamingAppData = System.getenv("APPDATA")?.let(Path::of)
            ?: error("Couldn't locate your Windows Start Menu apps folder.")
        val shortcut = roamingAppData.resolve(
            "Microsoft/Windows/Start Menu/Programs/Chrome Apps/Book Dog Boarding, Cat Sitting, Walking & Training - Rover.com.lnk"
        )
        check(Files.exists(shortcut)) { "Couldn't find the installed Rover Chrome app shortcut." }
        ProcessBuilder("explorer.exe", shortcut.toString()).start()
    }

    private fun extractAccessibilityScript(): Path {
        val script = Files.createTempFile("tmapp-rover-notifications-", ".ps1")
        try {
            val resource = RoverAppService::class.java.getResourceAsStream("/rover-notification-count.ps1")
                ?: error("Rover notification reader script is missing from TMApp.")
            resource.use { Files.copy(it, script, StandardCopyOption.REPLACE_EXISTING) }
            return script
        } catch (error: Exception) {
            Files.deleteIfExists(script)
            throw error
        }
    }
}

internal class FakeRoverNotificationService : RoverNotificationService {
    override suspend fun checkUnreadNotifications(): Int {
        delay(250)
        return 3
    }
}
