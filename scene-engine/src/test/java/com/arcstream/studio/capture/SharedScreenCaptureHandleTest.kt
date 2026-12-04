package com.arcstream.studio.capture

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Existing capture must be borrowed without another consent activity or service start. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SharedScreenCaptureHandleTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    @After fun cleanup() { ScreenCaptureRegistry.ended("test cleanup") }

    @Test fun multipleSceneRequestsReuseOneLiveService() {
        ScreenCaptureRegistry.beginning()
        ScreenCaptureRegistry.publishSize(1920, 1080)
        ScreenCaptureRegistry.capturing(true, true, true)
        lateinit var handle: ScreenShareHandle
        compose.setContent { handle = rememberScreenShare() }
        compose.runOnIdle {
            repeat(3) { handle.request() }
            assertEquals(ScreenCapture.State.LIVE, handle.session().state)
            assertEquals(1920, handle.session().width)
            assertNull(shadowOf(compose.activity).nextStartedActivityForResult)
            assertNull(shadowOf(compose.activity.application).nextStartedService)
        }
    }
    @Test fun requestingWhileSharedServiceStartsDoesNotLaunchAnotherConsent() {
        ScreenCaptureRegistry.beginning()
        lateinit var handle: ScreenShareHandle
        compose.setContent { handle = rememberScreenShare() }
        compose.runOnIdle {
            repeat(3) { handle.request() }
            assertEquals(ScreenCapture.State.REQUESTING, handle.session().state)
            assertNull(shadowOf(compose.activity).nextStartedActivityForResult)
        }
        compose.runOnIdle {
            ScreenCaptureRegistry.publishSize(1080, 1920)
            ScreenCaptureRegistry.capturing(true, true, true)
        }
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(ScreenCapture.State.LIVE, handle.session().state)
            assertEquals(1920, handle.session().height)
        }
    }
    @Test fun revocationUpdatesAllBorrowers() {
        ScreenCaptureRegistry.beginning()
        ScreenCaptureRegistry.capturing(true, true, true)
        lateinit var first: ScreenShareHandle
        lateinit var second: ScreenShareHandle
        compose.setContent { first = rememberScreenShare(); second = rememberScreenShare() }
        compose.runOnIdle { ScreenCaptureRegistry.ended("revoked") }
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(ScreenCapture.State.ENDED, first.session().state)
            assertEquals(ScreenCapture.State.ENDED, second.session().state)
        }
    }
}
