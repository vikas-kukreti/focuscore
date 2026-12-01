package com.focuscore

import android.os.Looper
import androidx.test.core.app.ActivityScenario
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * JVM launch test.
 *
 * GitHub-hosted runners cannot virtualise Android (no KVM/HVF), so this test
 * drives the real Activity lifecycle on the JVM. It catches the failures that
 * otherwise only appear on a device: a missing theme/resource, a ViewModel the
 * default factory cannot construct, or an exception thrown while the first
 * screen composes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MainActivityLaunchTest {

    @Test
    fun activityStartsAndComposesFirstScreen() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            // Robolectric's looper is paused; run the composition the activity
            // scheduled when setContent() was called.
            shadowOf(Looper.getMainLooper()).idle()
            scenario.onActivity { activity ->
                assertFalse("MainActivity finished during launch", activity.isFinishing)
            }
        }
    }
}
