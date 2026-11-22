package com.jubersaleem.mobilegamingstreamer.studio

import com.jubersaleem.mobilegamingstreamer.studio.navigation.SceneStudioNavState
import com.jubersaleem.mobilegamingstreamer.studio.navigation.SceneStudioRoute
import com.jubersaleem.mobilegamingstreamer.studio.navigation.decodeSceneStudioRoute
import com.jubersaleem.mobilegamingstreamer.studio.navigation.encodeSceneStudioRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R1 navigation tests: route transitions, back order, and restore
 * degradation. Pure JVM — runs in both kotlinc harnesses and
 * Gradle CI.
 */
class SceneStudioNavStateTest {
    @Test fun startsAtHome() {
        val nav = SceneStudioNavState()
        assertEquals(SceneStudioRoute.Home, nav.current)
        assertFalse(nav.canGoBackInStudio)
    }

    @Test fun openEditorBindsScene() {
        val nav = SceneStudioNavState()
        nav.openEditor("s1")
        assertEquals(SceneStudioRoute.Editor("s1"), nav.current)
        assertTrue(nav.canGoBackInStudio)
    }

    @Test fun openEditorIgnoresBlankIds() {
        val nav = SceneStudioNavState()
        nav.openEditor("  ")
        assertEquals(SceneStudioRoute.Home, nav.current)
        nav.openEditor("s1")
        nav.openEditor("")
        assertEquals(SceneStudioRoute.Editor("s1"), nav.current)
    }

    @Test fun backFromEditorReturnsHomeConsumed() {
        val nav = SceneStudioNavState(SceneStudioRoute.Editor("s1"))
        assertTrue(nav.handleBack())
        assertEquals(SceneStudioRoute.Home, nav.current)
    }

    @Test fun backFromHomeFallsThroughToStudio() {
        val nav = SceneStudioNavState()
        assertFalse(nav.handleBack())
        assertEquals(SceneStudioRoute.Home, nav.current)
    }

    @Test fun goHomeResetsEditor() {
        val nav = SceneStudioNavState(SceneStudioRoute.Editor("s1"))
        nav.goHome()
        assertEquals(SceneStudioRoute.Home, nav.current)
    }

    @Test fun deletedEditorTargetReturnsHome() {
        val nav = SceneStudioNavState(SceneStudioRoute.Editor("gone"))
        nav.onScenesChanged(listOf("kept"))
        assertEquals(SceneStudioRoute.Home, nav.current)
    }

    @Test fun survivingEditorTargetStays() {
        val nav = SceneStudioNavState(SceneStudioRoute.Editor("kept"))
        nav.onScenesChanged(listOf("kept", "other"))
        assertEquals(SceneStudioRoute.Editor("kept"), nav.current)
    }

    @Test fun emptySceneListReturnsHome() {
        val nav = SceneStudioNavState(SceneStudioRoute.Editor("s1"))
        nav.onScenesChanged(emptyList())
        assertEquals(SceneStudioRoute.Home, nav.current)
    }

    @Test fun routeEncodingRoundTrips() {
        assertEquals("home", encodeSceneStudioRoute(SceneStudioRoute.Home))
        assertEquals("editor:s1", encodeSceneStudioRoute(SceneStudioRoute.Editor("s1")))
        val nav = SceneStudioNavState(SceneStudioRoute.Editor("s1"))
        assertEquals("editor:s1", nav.encode())
    }

    @Test fun routeDecodingDegradesToHome() {
        val known = listOf("s1")
        assertEquals(SceneStudioRoute.Home, decodeSceneStudioRoute(null, known))
        assertEquals(SceneStudioRoute.Home, decodeSceneStudioRoute("", known))
        assertEquals(SceneStudioRoute.Home, decodeSceneStudioRoute("home", known))
        assertEquals(SceneStudioRoute.Home, decodeSceneStudioRoute("bogus", known))
        assertEquals(SceneStudioRoute.Home, decodeSceneStudioRoute("editor:", known))
        assertEquals(SceneStudioRoute.Home, decodeSceneStudioRoute("editor:ghost", known))
        assertEquals(SceneStudioRoute.Home, decodeSceneStudioRoute("editor: s1 ", emptyList()))
        assertEquals(
            SceneStudioRoute.Editor("s1"),
            decodeSceneStudioRoute("editor:s1", known)
        )
        assertEquals(
            SceneStudioRoute.Editor("s1"),
            decodeSceneStudioRoute("  editor:s1  ", known)
        )
    }
}
