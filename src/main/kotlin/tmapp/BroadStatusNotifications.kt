package tmapp

import tmapp.environment.*
import java.util.prefs.Preferences

internal data class BroadStatusNotificationState(
    val gmailConnected: Boolean,
    val hasGmailClientId: Boolean,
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
        DevEnvironment.NORMAL -> BroadStatusNotificationService(
            gmail = GmailService(),
            preferences = PreferencesWrapperImpl(Preferences.userNodeForPackage(BroadStatusTab::class.java)),
            rover = RoverAppService()
        )

        DevEnvironment.DEV_ENV_1 -> createFake(useRealRoverCheck = false)
        DevEnvironment.DEV_ENV_2 -> createFake(useRealRoverCheck = true)
    }

    private fun createFake(useRealRoverCheck: Boolean): BroadStatusNotifications {
        val preferences = FakePreferencesWrapper(useRealRoverCheck)
        val rover = if (useRealRoverCheck) RoverAppService() else FakeRoverNotificationService()
        val gmail = GmailService(
            client = FakeGmailHttpClient.create(),
            preferences = preferences,
            clientIdOverride = FakeGmailHttpClient.CLIENT_ID,
            httpServerFactory = FakeHttpServerFactory()
        )
        return BroadStatusNotificationService(gmail, preferences, rover)
    }
}

internal enum class DevEnvironment { NORMAL, DEV_ENV_1, DEV_ENV_2 }

private class BroadStatusNotificationService(
    private val gmail: GmailService,
    private val preferences: PreferencesWrapper,
    private val rover: RoverNotificationService
) : BroadStatusNotifications {
    override val gmailConnected: Boolean get() = gmail.isConnected
    override val initialState = BroadStatusNotificationState(
        gmailConnected = gmail.isConnected,
        hasGmailClientId = gmail.hasClientId,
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

internal const val LAST_REPLY_CHECK_KEY = "gmailLastReplyCheckAt"
internal const val GMAIL_REPLY_COUNT_KEY = "gmailLastReplyCount"
internal const val UNKNOWN_REPLY_COUNT = -2
internal const val FAILED_REPLY_CHECK = -1
internal const val ROVER_UNREAD_COUNT_KEY = "roverUnreadNotificationCount"
internal const val ROVER_LAST_CHECK_KEY = "roverLastNotificationCheckAt"
internal const val ROVER_CHECK_INTERVAL_MS = 3 * 60 * 60 * 1000L
