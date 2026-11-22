package com.jubersaleem.mobilegamingstreamer.studio.uitest

import com.jubersaleem.mobilegamingstreamer.studio.editor.SceneEditorState
import com.jubersaleem.mobilegamingstreamer.studio.editor.decodeEditorSelections
import com.jubersaleem.mobilegamingstreamer.studio.editor.encodeEditorSelections
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R3 editor-session holder tests. Plain JUnit (Compose state works
 * on JVM unit tests) — runs under Gradle CI; excluded from the
 * kotlinc harness by the uitest/ convention.
 */
class SceneEditorStateTest {
    @Test fun startsUnselected() {
        assertNull(SceneEditorState().selectedLayerId("s1"))
    }

    @Test fun selectAndClearPerScene() {
        val state = SceneEditorState()
        state.selectLayer("s1", "l1")
        state.selectLayer("s2", "l9")
        assertEquals("l1", state.selectedLayerId("s1"))
        assertEquals("l9", state.selectedLayerId("s2"))
        state.selectLayer("s1", null)
        assertNull(state.selectedLayerId("s1"))
        assertEquals("l9", state.selectedLayerId("s2"))
    }

    @Test fun blankSceneIdsIgnored() {
        val state = SceneEditorState()
        state.selectLayer("  ", "l1")
        assertTrue(state.snapshot().isEmpty())
    }

    @Test fun clearAndRetainPruneSessions() {
        val state = SceneEditorState()
        state.selectLayer("s1", "l1")
        state.selectLayer("s2", "l2")
        state.clearScene("s1")
        assertNull(state.selectedLayerId("s1"))
        state.retainScenes(listOf("gone"))
        assertNull(state.selectedLayerId("s2"))
    }

    @Test fun snapshotRestoreRoundTrips() {
        val state = SceneEditorState()
        state.selectLayer("s1", "l1")
        state.selectLayer("s2", "l2")
        val restored = SceneEditorState()
        restored.restore(state.snapshot())
        assertEquals("l1", restored.selectedLayerId("s1"))
        assertEquals("l2", restored.selectedLayerId("s2"))
    }

    @Test fun selectionCodecRoundTripsAndEscapes() {
        val snapshot = mapOf("s=1" to "l;1", "s\\2" to "l\n2")
        val encoded = encodeEditorSelections(snapshot)
        assertEquals(snapshot, decodeEditorSelections(encoded))
    }

    @Test fun selectionCodecDegradesOnGarbage() {
        assertTrue(decodeEditorSelections(null).isEmpty())
        assertTrue(decodeEditorSelections("").isEmpty())
        assertTrue(decodeEditorSelections("no-equals-here").isEmpty())
        assertEquals(
            mapOf("s1" to "l1"),
            decodeEditorSelections("bogus\ns1=l1\n=non\nblank=")
        )
    }
}
