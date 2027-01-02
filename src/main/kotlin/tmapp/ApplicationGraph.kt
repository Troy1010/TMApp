package tmapp

import dagger.Binds
import dagger.BindsInstance
import dagger.Component
import dagger.Module
import dagger.Provides
import java.net.http.HttpClient
import java.time.Duration
import java.util.prefs.Preferences
import javax.inject.Qualifier
import javax.inject.Singleton
import tmapp.environment.FakeGmailHttpClient
import tmapp.environment.FakeHttpServerFactory
import tmapp.environment.FakePreferencesWrapper
import tmapp.environment.FakeRoverNotificationService
import tmapp.environment.HttpClientWrapper
import tmapp.environment.HttpClientWrapperImpl
import tmapp.environment.PreferencesWrapper
import tmapp.environment.PreferencesWrapperImpl
import tmapp.environment.RoverAppService
import tmapp.environment.RoverNotificationService

@Singleton
@Component(modules = [ApplicationModule::class])
internal interface ApplicationComponent {
    fun broadStatusTab(): BroadStatusTab
    fun jobSearchTab(): JobSearchTab

    @Component.Factory
    interface Factory {
        fun create(@BindsInstance devEnvironment: DevEnvironment): ApplicationComponent
    }
}

@Module
internal abstract class ApplicationModule {
    @Binds
    @Singleton
    abstract fun bindBroadStatusNotifications(
        service: BroadStatusNotificationService
    ): BroadStatusNotifications

    companion object {
        @Provides
        @JvmStatic
        @Singleton
        fun providePreferencesWrapper(devEnvironment: DevEnvironment): PreferencesWrapper =
            when (devEnvironment) {
                DevEnvironment.NORMAL -> PreferencesWrapperImpl(
                    Preferences.userNodeForPackage(BroadStatusTab::class.java)
                )
                DevEnvironment.DEV_ENV_1 -> FakePreferencesWrapper(useRealRoverCheck = false)
                DevEnvironment.DEV_ENV_2 -> FakePreferencesWrapper(useRealRoverCheck = true)
            }

        @Provides
        @JvmStatic
        @Singleton
        fun provideRoverNotificationService(devEnvironment: DevEnvironment): RoverNotificationService =
            when (devEnvironment) {
                DevEnvironment.NORMAL, DevEnvironment.DEV_ENV_2 -> RoverAppService()
                DevEnvironment.DEV_ENV_1 -> FakeRoverNotificationService()
            }

        @Provides
        @JvmStatic
        @Singleton
        fun provideGmailService(
            devEnvironment: DevEnvironment,
            preferences: PreferencesWrapper
        ): GmailService = when (devEnvironment) {
            DevEnvironment.NORMAL -> GmailService()
            DevEnvironment.DEV_ENV_1, DevEnvironment.DEV_ENV_2 -> GmailService(
                client = FakeGmailHttpClient.create(),
                preferences = preferences,
                clientIdOverride = FakeGmailHttpClient.CLIENT_ID,
                httpServerFactory = FakeHttpServerFactory()
            )
        }

        @Provides
        @JvmStatic
        @Singleton
        @JobSearchHttpClient
        fun provideJobSearchHttpClient(): HttpClientWrapper = HttpClientWrapperImpl(
            HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(12))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build()
        )

        @Provides
        @JvmStatic
        fun provideJobSearchService(@JobSearchHttpClient client: HttpClientWrapper): JobSearchService =
            JobSearchService(client)
    }
}

@Qualifier
@Retention(AnnotationRetention.BINARY)
internal annotation class JobSearchHttpClient
