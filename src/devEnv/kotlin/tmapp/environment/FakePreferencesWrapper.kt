package tmapp.environment

import tmapp.GMAIL_ACCOUNT_EMAILS_KEY
import tmapp.GMAIL_CALENDAR_AUTHORIZED_ACCOUNT_EMAILS_KEY
import tmapp.GMAIL_REPLY_COUNT_KEY
import tmapp.ROVER_CHECK_INTERVAL_MS
import tmapp.ROVER_LAST_CHECK_KEY
import tmapp.ROVER_UNREAD_COUNT_KEY
import tmapp.UNKNOWN_REPLY_COUNT
import tmapp.gmailRefreshTokenPreferenceKey
import com.google.gson.Gson

internal class FakePreferencesWrapper(
    useRealRoverCheck: Boolean = false
) : PreferencesWrapper {
    private val values = mutableMapOf<String, Any>()

    init {
        put(GMAIL_ACCOUNT_EMAILS_KEY, Gson().toJson(listOf(FAKE_GMAIL_ACCOUNT)))
        put(gmailRefreshTokenPreferenceKey(FAKE_GMAIL_ACCOUNT), FAKE_GMAIL_REFRESH_TOKEN)
        put(GMAIL_CALENDAR_AUTHORIZED_ACCOUNT_EMAILS_KEY, Gson().toJson(listOf(FAKE_GMAIL_ACCOUNT)))
        putInt(GMAIL_REPLY_COUNT_KEY, UNKNOWN_REPLY_COUNT)
        if (!useRealRoverCheck) putInt(ROVER_UNREAD_COUNT_KEY, 3)
        // Keep the fake timestamp stale so startup exercises the automatic Rover check path.
        putLong(ROVER_LAST_CHECK_KEY, System.currentTimeMillis() - ROVER_CHECK_INTERVAL_MS - 1L)
    }

    override fun get(key: String, defaultValue: String?): String? = values[key] as? String ?: defaultValue
    override fun getInt(key: String, defaultValue: Int): Int = values[key] as? Int ?: defaultValue
    override fun getLong(key: String, defaultValue: Long): Long = values[key] as? Long ?: defaultValue
    override fun put(key: String, value: String) { values[key] = value }
    override fun putInt(key: String, value: Int) { values[key] = value }
    override fun putLong(key: String, value: Long) { values[key] = value }
    override fun remove(key: String) { values.remove(key) }
}

private const val FAKE_GMAIL_ACCOUNT = "fake-inbox@example.test"
private const val FAKE_GMAIL_REFRESH_TOKEN = "fake-refresh-token"
