package tmapp.environment

import kotlinx.coroutines.delay

internal class FakeRoverNotificationService : RoverNotificationService {
    override suspend fun checkUnreadNotifications(): Int {
        delay(250)
        return 3
    }
}
