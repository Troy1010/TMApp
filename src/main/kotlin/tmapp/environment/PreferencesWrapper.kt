package tmapp.environment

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
