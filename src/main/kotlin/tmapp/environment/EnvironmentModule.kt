package tmapp.environment

import dagger.Module
import dagger.Provides
import tmapp.BroadStatusTab
import tmapp.DevEnvironment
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

internal class FakeEnvironmentModule private constructor(
    preferences: PreferencesWrapper,
    rover: RoverNotificationService,
    gmail: GmailService
) : EnvironmentModule(preferences, rover, gmail) {
    companion object {
        fun create(devEnvironment: DevEnvironment): FakeEnvironmentModule {
            val preferences = FakePreferencesWrapper(
                useRealRoverCheck = devEnvironment == DevEnvironment.DEV_ENV_2
            )
            val rover = if (devEnvironment == DevEnvironment.DEV_ENV_2) {
                RoverAppService()
            } else {
                FakeRoverNotificationService()
            }
            val gmail = GmailService(
                client = FakeGmailHttpClient.create(),
                preferences = preferences,
                clientIdOverride = FakeGmailHttpClient.CLIENT_ID,
                httpServerFactory = FakeHttpServerFactory()
            )
            return FakeEnvironmentModule(preferences, rover, gmail)
        }
    }
}
