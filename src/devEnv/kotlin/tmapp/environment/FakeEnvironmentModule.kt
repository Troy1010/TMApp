package tmapp.environment

import tmapp.DevEnvironment
import tmapp.GmailService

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
