package tmapp

import tmapp.environment.*
import javax.inject.Inject

internal data class BroadStatusNotificationState(
    val gmailConnected: Boolean,
    val hasGmailClientId: Boolean,
    val emailScanComplete: Boolean,
    val emailResponses: List<JobEmailResponse>,
    val savedReplyCount: Int,
    val lastReplyCheckAt: Long?,
    val lastCalendarCheckAt: Long?,
    val roverUnreadCount: Int?,
    val lastRoverCheckAt: Long?
)

internal interface BroadStatusNotifications {
    val initialState: BroadStatusNotificationState
    val gmailAccounts: List<String>
    val calendarAuthorizedAccounts: List<String>
    val gmailConnected: Boolean
    val replyCheckPending: Boolean
    val calendarCheckPending: Boolean

    suspend fun connectGmail(expectedAccountEmail: String? = null): String
    fun disconnectGmail(accountEmail: String)
    fun findReplies(appliedListings: List<AppliedListing>): GmailReplyScan
    fun markReplyCheckPending()
    fun findUpcomingCalendarEvents(): CalendarEventScan
    fun markCalendarCheckPending()
    fun saveCalendarCheck(checkedAt: Long)
    suspend fun checkRoverNotifications(): Int
    fun saveReplyCheck(checkedAt: Long, responseCount: Int)
    fun saveRoverCheck(checkedAt: Long, unreadCount: Int?)
}

internal class BroadStatusNotificationService @Inject constructor(
    private val gmail: GmailService,
    private val calendar: GoogleCalendarService,
    private val preferences: PreferencesWrapper,
    private val rover: RoverNotificationService
) : BroadStatusNotifications {
    override val gmailAccounts: List<String> get() = gmail.connectedAccounts
    override val calendarAuthorizedAccounts: List<String> get() = gmail.calendarAuthorizedAccounts
    override val gmailConnected: Boolean get() = gmail.isConnected
    override val replyCheckPending: Boolean
        get() = preferences.getInt(GMAIL_REPLY_COUNT_KEY, UNKNOWN_REPLY_COUNT) == UNKNOWN_REPLY_COUNT
    override val calendarCheckPending: Boolean
        get() = preferences.getInt(CALENDAR_CHECK_PENDING_KEY, 0) == 1
    override val initialState = BroadStatusNotificationState(
        gmailConnected = gmail.isConnected,
        hasGmailClientId = gmail.hasClientId,
        emailScanComplete = false,
        emailResponses = emptyList(),
        savedReplyCount = preferences.getInt(GMAIL_REPLY_COUNT_KEY, UNKNOWN_REPLY_COUNT),
        lastReplyCheckAt = preferences.getLong(LAST_REPLY_CHECK_KEY, 0L).takeIf { it > 0L },
        lastCalendarCheckAt = preferences.getLong(LAST_CALENDAR_CHECK_KEY, 0L).takeIf { it > 0L },
        roverUnreadCount = preferences.getInt(ROVER_UNREAD_COUNT_KEY, -1).takeIf { it >= 0 },
        lastRoverCheckAt = preferences.getLong(ROVER_LAST_CHECK_KEY, 0L).takeIf { it > 0L }
    )

    override suspend fun connectGmail(expectedAccountEmail: String?): String = gmail.connect(expectedAccountEmail)
    override fun disconnectGmail(accountEmail: String) = gmail.disconnect(accountEmail)
    override fun findReplies(appliedListings: List<AppliedListing>) = gmail.findReplies(appliedListings)
    override fun findUpcomingCalendarEvents() = calendar.findUpcomingEvents()
    override fun markReplyCheckPending() = preferences.putInt(GMAIL_REPLY_COUNT_KEY, UNKNOWN_REPLY_COUNT)
    override fun markCalendarCheckPending() = preferences.putInt(CALENDAR_CHECK_PENDING_KEY, 1)
    override fun saveCalendarCheck(checkedAt: Long) {
        preferences.putLong(LAST_CALENDAR_CHECK_KEY, checkedAt)
        preferences.putInt(CALENDAR_CHECK_PENDING_KEY, 0)
    }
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
internal const val LAST_CALENDAR_CHECK_KEY = "calendarLastCheckAt"
internal const val CALENDAR_CHECK_PENDING_KEY = "calendarCheckPending"
internal const val GMAIL_REPLY_COUNT_KEY = "gmailLastReplyCount"
internal const val UNKNOWN_REPLY_COUNT = -2
internal const val FAILED_REPLY_CHECK = -1
internal const val ROVER_UNREAD_COUNT_KEY = "roverUnreadNotificationCount"
internal const val ROVER_LAST_CHECK_KEY = "roverLastNotificationCheckAt"
internal const val ROVER_CHECK_INTERVAL_MS = 3 * 60 * 60 * 1000L
