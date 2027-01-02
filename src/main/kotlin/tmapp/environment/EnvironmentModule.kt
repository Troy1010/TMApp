package tmapp.environment

import dagger.Module
import dagger.Provides
import tmapp.BroadStatusTab
import tmapp.GmailService
import java.util.prefs.Preferences
import javax.inject.Singleton

@Module
internal open class EnvironmentModule(
    private val preferences: PreferencesWrapper,
    private val rover: RoverNotificationService,
    private val gmail: GmailService
) {
    @Provides
    @Singleton
    fun providePreferencesWrapper(): PreferencesWrapper = preferences

    @Provides
    @Singleton
    fun provideRoverNotificationService(): RoverNotificationService = rover

    @Provides
    @Singleton
    fun provideGmailService(): GmailService = gmail

    companion object {
        fun real(): EnvironmentModule = EnvironmentModule(
            preferences =
                PreferencesWrapperImpl(
                    Preferences.userNodeForPackage(BroadStatusTab::class.java)
                ),
            rover = RoverAppService(),
            gmail = GmailService()
        )
    }
}
