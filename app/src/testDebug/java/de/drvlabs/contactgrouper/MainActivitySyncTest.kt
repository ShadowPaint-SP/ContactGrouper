package de.drvlabs.contactgrouper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MainActivitySyncTest {
    @Test
    fun recreatedScreenObservesTheSameSyncConfirmationsAndSettings() {
        val screens = mutableListOf<MainActivityBootstrap>()
        MainActivity.bootstrapOverride = { activity, reporter ->
            activity.bootstrapApp(reporter).also { screens.add(it) }
        }
        try {
            Robolectric.buildActivity(MainActivity::class.java).use { controller ->
                controller.setup().recreate()
                assertEquals(2, screens.size)
                val screen = screens.last()
                assertSame(screens.first().groupViewModel, screen.groupViewModel)
                assertSame(
                    screen.groupViewModel.pendingDeviceSyncRingtoneConfirmation,
                    screen.appContainer.groupsRepository.pendingDeviceSyncRingtoneConfirmation
                )
                assertSame(screen.settingsViewModel.settings, screen.appContainer.appSettingsRepository.settings)
            }
        } finally {
            MainActivity.bootstrapOverride = null
        }
    }
}
