package com.focuscore

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.focuscore.data.TimerStore
import org.junit.Assert.assertEquals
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

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-night")
    fun activityComposesDarkPhoneShellWithBottomNavigation() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            shadowOf(Looper.getMainLooper()).idle()
            scenario.onActivity { activity ->
                assertFalse("MainActivity finished during dark phone launch", activity.isFinishing)
            }
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w900dp-h700dp")
    fun activityComposesWideSidebarShell() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            shadowOf(Looper.getMainLooper()).idle()
            scenario.onActivity { activity ->
                assertFalse("MainActivity finished during wide launch", activity.isFinishing)
            }
        }
    }

    @Test
    fun deepLinkPairingSavesOnColdStartAndWarmStartAndIgnoresMalformed() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        TimerStore.saveSyncSettings(context, "", "")

        val coldUri = "focuscore://pair?v=1&url=http%3A%2F%2F192.168.1.10%3A5123&token=0123456789abcdef0123456789abcdef"
        val coldIntent = Intent(Intent.ACTION_VIEW, Uri.parse(coldUri), context, MainActivity::class.java)
        ActivityScenario.launch<MainActivity>(coldIntent).use { scenario ->
            shadowOf(Looper.getMainLooper()).idle()
            scenario.onActivity { activity ->
                assertFalse(activity.isFinishing)
            }
            assertEquals(
                "http://192.168.1.10:5123" to "0123456789abcdef0123456789abcdef",
                TimerStore.syncSettings(context),
            )

            // Malformed deep link via onNewIntent must leave existing settings intact.
            val badIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("focuscore://pair?v=99&url=ftp%3A%2F%2Fbad&token=short"),
                context,
                MainActivity::class.java,
            )
            scenario.onActivity { activity ->
                InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(activity, badIntent)
            }
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(
                "http://192.168.1.10:5123" to "0123456789abcdef0123456789abcdef",
                TimerStore.syncSettings(context),
            )

            // Valid warm-start deep link via onNewIntent updates settings immediately.
            val warmUri = "focuscore://pair?v=1&url=https%3A%2F%2Fsync.example.com&token=fedcba9876543210fedcba9876543210"
            val warmIntent = Intent(Intent.ACTION_VIEW, Uri.parse(warmUri), context, MainActivity::class.java)
            scenario.onActivity { activity ->
                InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(activity, warmIntent)
            }
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(
                "https://sync.example.com" to "fedcba9876543210fedcba9876543210",
                TimerStore.syncSettings(context),
            )
        }
    }
}
