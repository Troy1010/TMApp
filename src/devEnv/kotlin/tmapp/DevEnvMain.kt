package tmapp

import tmapp.environment.EnvironmentModule
import tmapp.environment.FakeEnvironmentModule

fun main(args: Array<String>) {
    val devEnvironment = when {
        args.any { it.equals("--dev-env-2", ignoreCase = true) } -> DevEnvironment.DEV_ENV_2
        args.any { it.equals("--dev-env-1", ignoreCase = true) || it.equals("--fake-notifications", ignoreCase = true) } -> DevEnvironment.DEV_ENV_1
        else -> DevEnvironment.NORMAL
    }
    val component: ApplicationGraph = when (devEnvironment) {
        DevEnvironment.NORMAL -> DaggerApplicationComponent.builder()
            .environmentModule(EnvironmentModule.real())
            .build()
        DevEnvironment.DEV_ENV_1, DevEnvironment.DEV_ENV_2 ->
            DaggerDevEnvironmentApplicationComponent.builder()
                .environmentModule(FakeEnvironmentModule.create(devEnvironment))
                .build()
    }
    val windowTitle = when (devEnvironment) {
        DevEnvironment.NORMAL -> "TMApp"
        DevEnvironment.DEV_ENV_1 -> "TMApp — DevEnv1"
        DevEnvironment.DEV_ENV_2 -> "TMApp — DevEnv2"
    }
    launchTMApp(component, windowTitle)
}
