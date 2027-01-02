package tmapp

import kotlinx.coroutines.delay
import java.util.prefs.Preferences

internal data class BroadStatusNotificationState(
    val gmailConnected: Boolean,
    val hasGmailClientId: Boolean,
    val canDisconnectGmail: Boolean,
    val gmailConnectionLabel: String?,
    val responseHeading: String,
    val unlinkedMessageLabel: String,
    val emailScanComplete: Boolean,
    val emailResponses: List<JobEmailResponse>,
    val savedReplyCount: Int,
    val lastReplyCheckAt: Long?,
    val roverUnreadCount: Int?,
    val lastRoverCheckAt: Long?
)

internal interface BroadStatusNotifications {
    val initialState: BroadStatusNotificationState
    val gmailConnected: Boolean

    suspend fun connectGmail()
    fun disconnectGmail()
    fun findReplies(appliedListings: List<AppliedListing>): List<JobEmailResponse>
    suspend fun checkRoverNotifications(): Int
    fun saveReplyCheck(checkedAt: Long, responseCount: Int)
    fun saveRoverCheck(checkedAt: Long, unreadCount: Int?)
}

internal object BroadStatusNotificationsFactory {
    fun create(devEnvironment: DevEnvironment): BroadStatusNotifications = when (devEnvironment) {
        DevEnvironment.NORMAL -> LiveBroadStatusNotifications()
        DevEnvironment.DEV_ENV_1 -> SampleBroadStatusNotifications(useRealRoverCheck = false)
        DevEnvironment.DEV_ENV_2 -> SampleBroadStatusNotifications(useRealRoverCheck = true)
    }
}

internal enum class DevEnvironment { NORMAL, DEV_ENV_1, DEV_ENV_2 }

private class LiveBroadStatusNotifications : BroadStatusNotifications {
    private val gmail = GmailService()
    private val rover = RoverAppService()
    private val preferences = Preferences.userNodeForPackage(BroadStatusTab::class.java)

    override val gmailConnected: Boolean get() = gmail.isConnected
    override val initialState = BroadStatusNotificationState(
        gmailConnected = gmail.isConnected,
        hasGmailClientId = gmail.hasClientId,
        canDisconnectGmail = true,
        gmailConnectionLabel = null,
        responseHeading = "Possible job-related replies · verify each match",
        unlinkedMessageLabel = "Open in Gmail",
        emailScanComplete = false,
        emailResponses = emptyList(),
        savedReplyCount = preferences.getInt(GMAIL_REPLY_COUNT_KEY, UNKNOWN_REPLY_COUNT),
        lastReplyCheckAt = preferences.getLong(LAST_REPLY_CHECK_KEY, 0L).takeIf { it > 0L },
        roverUnreadCount = preferences.getInt(ROVER_UNREAD_COUNT_KEY, -1).takeIf { it >= 0 },
        lastRoverCheckAt = preferences.getLong(ROVER_LAST_CHECK_KEY, 0L).takeIf { it > 0L }
    )

    override suspend fun connectGmail() = gmail.connect()
    override fun disconnectGmail() = gmail.disconnect()
    override fun findReplies(appliedListings: List<AppliedListing>) = gmail.findReplies(appliedListings)
    override suspend fun checkRoverNotifications(): Int = rover.checkUnreadNotifications()

    override fun saveReplyCheck(checkedAt: Long, responseCount: Int) {
        preferences.putLong(LAST_REPLY_CHECK_KEY, checkedAt)
        preferences.putInt(GMAIL_REPLY_COUNT_KEY, responseCount)
    }

    override fun saveRoverCheck(checkedAt: Long, unreadCount: Int?) {
        preferences.putLong(ROVER_LAST_CHECK_KEY, checkedAt)
        unreadCount?.let { preferences.putInt(ROVER_UNREAD_COUNT_KEY, it) }
    }
}

private class SampleBroadStatusNotifications(
    private val useRealRoverCheck: Boolean
) : BroadStatusNotifications {
    private val sampleTime = System.currentTimeMillis()
    private val rover = if (useRealRoverCheck) RoverAppService() else null
    override val gmailConnected = true
    override val initialState = BroadStatusNotificationState(
        gmailConnected = true,
        hasGmailClientId = false,
        canDisconnectGmail = false,
        gmailConnectionLabel = "Fake data mode",
        responseHeading = "Sample responses",
        unlinkedMessageLabel = "Sample message · no email opened",
        emailScanComplete = true,
        emailResponses = sampleResponses(sampleTime),
        savedReplyCount = 2,
        lastReplyCheckAt = sampleTime,
        roverUnreadCount = if (useRealRoverCheck) null else 3,
        // Keep the sample timestamp stale so startup exercises the automatic Rover check path.
        lastRoverCheckAt = sampleTime - ROVER_CHECK_INTERVAL_MS - 1L
    )

    override suspend fun connectGmail() = Unit
    override fun disconnectGmail() = Unit
    override fun findReplies(appliedListings: List<AppliedListing>): List<JobEmailResponse> {
        return sampleResponses(System.currentTimeMillis())
    }

    override suspend fun checkRoverNotifications(): Int {
        rover?.let { return it.checkUnreadNotifications() }
        delay(250)
        return 3
    }

    override fun saveReplyCheck(checkedAt: Long, responseCount: Int) = Unit
    override fun saveRoverCheck(checkedAt: Long, unreadCount: Int?) = Unit

    private fun sampleResponses(now: Long): List<JobEmailResponse> {
        val firstJob = Job(
            title = "Android Developer",
            company = "Demo Mobility",
            location = "Remote",
            url = "https://example.test/jobs/android-developer",
            source = "Demo",
            arrangement = "Remote",
            employment = "Full Time",
            salary = "\$100,000–\$120,000/yr",
            description = "Sample listing for fake notification mode."
        )
        val secondJob = Job(
            title = "Kotlin Software Engineer",
            company = "Sample Systems",
            location = "Remote",
            url = "https://example.test/jobs/kotlin-engineer",
            source = "Demo",
            arrangement = "Remote",
            employment = "Full Time",
            salary = "\$95,000–\$115,000/yr",
            description = "Sample listing for fake notification mode."
        )
        return listOf(
            JobEmailResponse(
                messageId = "demo-message-1",
                threadId = "",
                job = firstJob,
                sender = "recruiting@demo-mobility.example.test",
                subject = "We received your Android Developer application",
                receivedAt = now - 45 * 60 * 1000L,
                snippet = "Thanks for applying. Our recruiting team will review your application."
            ),
            JobEmailResponse(
                messageId = "demo-message-2",
                threadId = "",
                job = secondJob,
                sender = "careers@sample-systems.example.test",
                subject = "Next steps for your Kotlin Engineer application",
                receivedAt = now - 2 * 60 * 60 * 1000L,
                snippet = "We would like to schedule an introductory conversation."
            )
        )
    }
}

internal const val LAST_REPLY_CHECK_KEY = "gmailLastReplyCheckAt"
internal const val GMAIL_REPLY_COUNT_KEY = "gmailLastReplyCount"
internal const val UNKNOWN_REPLY_COUNT = -2
internal const val FAILED_REPLY_CHECK = -1
private const val ROVER_UNREAD_COUNT_KEY = "roverUnreadNotificationCount"
private const val ROVER_LAST_CHECK_KEY = "roverLastNotificationCheckAt"
private const val ROVER_CHECK_INTERVAL_MS = 3 * 60 * 60 * 1000L
