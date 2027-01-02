package tmapp

import dagger.Component
import javax.inject.Singleton
import tmapp.environment.EnvironmentModule

@Singleton
@Component(modules = [ApplicationModule::class, EnvironmentModule::class])
internal interface DevEnvironmentApplicationComponent : ApplicationGraph {
    @Component.Builder
    interface Builder {
        fun environmentModule(module: EnvironmentModule): Builder
        fun build(): DevEnvironmentApplicationComponent
    }
}
