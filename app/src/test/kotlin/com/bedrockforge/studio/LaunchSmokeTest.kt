package com.bedrockforge.studio

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@ConscryptMode(ConscryptMode.Mode.OFF)
class LaunchSmokeTest {

    @Test
    fun applicationStarts() {
        val app = ApplicationProvider.getApplicationContext<BedrockForgeApp>()
        assertNotNull(app.container)
    }

    @Test
    fun mainActivityCreatesWithoutCrash() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        assertNotNull(activity)
        assertNotNull(activity.window.decorView)
    }
}
