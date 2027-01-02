package tmapp.environment

import tmapp.GMAIL_REFRESH_TOKEN_KEY
import tmapp.GMAIL_REPLY_COUNT_KEY
import tmapp.ROVER_CHECK_INTERVAL_MS
import tmapp.ROVER_LAST_CHECK_KEY
import tmapp.ROVER_UNREAD_COUNT_KEY
import tmapp.UNKNOWN_REPLY_COUNT
import java.util.prefs.Preferences

internal interface PreferencesWrapper {
    fun get(key: String, defaultValue: String?): String?
    fun getInt(key: String, defaultValue: Int): Int
    fun getLong(key: String, defaultValue: Long): Long
    fun put(key: String, value: String)
    fun putInt(key: String, value: Int)
    fun putLong(key: String, value: Long)
    fun remove(key: String)
}

internal class FakePreferencesWrapper(
    useRealRoverCheck: Boolean = false
) : PreferencesWrapper {
    private val values = mutableMapOf<String, Any>()

    init {
        put(GMAIL_REFRESH_TOKEN_KEY, FAKE_GMAIL_REFRESH_TOKEN)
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

private const val FAKE_GMAIL_REFRESH_TOKEN = "fake-refresh-token"

internal class PreferencesWrapperImpl(
    private val preferences: Preferences
) : PreferencesWrapper {
    override fun get(key: String, defaultValue: String?): String? = preferences.get(key, defaultValue)
    override fun getInt(key: String, defaultValue: Int): Int = preferences.getInt(key, defaultValue)
    override fun getLong(key: String, defaultValue: Long): Long = preferences.getLong(key, defaultValue)
    override fun put(key: String, value: String) = preferences.put(key, value)
    override fun putInt(key: String, value: Int) = preferences.putInt(key, value)
    override fun putLong(key: String, value: Long) = preferences.putLong(key, value)
    override fun remove(key: String) = preferences.remove(key)
}
