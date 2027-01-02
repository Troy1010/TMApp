package tmapp

import dagger.Binds
import dagger.Component
import dagger.Module
import dagger.Provides
import java.net.http.HttpClient
import java.time.Duration
import javax.inject.Qualifier
import javax.inject.Singleton
import tmapp.environment.EnvironmentModule
import tmapp.environment.HttpClientWrapper
import tmapp.environment.HttpClientWrapperImpl

@Singleton
@Component(modules = [ApplicationModule::class, EnvironmentModule::class])
internal interface ApplicationComponent : ApplicationGraph {
    @Component.Builder
    interface Builder {
        fun environmentModule(module: EnvironmentModule): Builder
        fun build(): ApplicationComponent
    }
}

internal interface ApplicationGraph {
    fun broadStatusTab(): BroadStatusTab
    fun jobSearchTab(): JobSearchTab
    fun gmailSettingsScreen(): GmailSettingsScreen
    fun tmAlgorithmTab(): TMAlgorithmTab
    fun miscTab(): MiscTab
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
