package com.jubersaleem.mobilegamingstreamer.scene

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Master prompt phase 2: the scene editor's undo/redo engine. TEST TYPE:
 * UNIT — pure Kotlin executed on the JVM.
 */
class SceneUndoRedoTest {

    private fun scene(text: String) = StreamScene(
        id = "s1",
        name = "S",
        layers = listOf(
            StreamSceneLayer(
                id = "layer-1",
                text = text,
                anchor = SceneOverlayAnchor.BOTTOM_LEFT,
                zOrder = 1,
                marginPx = 24,
                maxWidthPx = 1920,
                alpha = 1f,
                kind = SceneLayerKind.TEXT
            )
        )
    )

    @Test
    fun undoRestoresThePreEditStateAndRedoRestoresTheEdit() {
        val history = SceneUndoRedo()
        val original = scene("before")
        history.commit(original)
        val edited = scene("after")
        val undone = history.undo(edited)!!
        assertEquals("before", undone.layers.single().text)
        val redone = history.redo(undone)!!
        assertEquals("after", redone.layers.single().text)
    }

    @Test
    fun undoOnEmptyHistoryReturnsNullAndKeepsTheCurrentState() {
        val history = SceneUndoRedo()
        assertNull(history.undo(scene("x")))
        assertFalse(history.canUndo())
        assertFalse(history.canRedo())
    }

    @Test
    fun aFreshCommitClearsTheRedoBranch() {
        val history = SceneUndoRedo()
        history.commit(scene("v1"))          // past: [v1]
        val v2 = history.undo(scene("v2"))!! // past: [], future: [v2]
        assertEquals("v1", v2.layers.single().text)
        // A NEW edit from v1 must invalidate the redo branch (standard
        // editor semantics — no stale futures).
        history.commit(v2)
        val v3 = scene("v3")
        assertFalse(history.canRedo())
        assertEquals("v1", history.undo(v3)!!.layers.single().text)
    }

    @Test
    fun historyIsBoundedAndEvictsTheOldest() {
        val history = SceneUndoRedo(capacity = 3)
        for (i in 1..5) history.commit(scene("v$i"))
        // Only the last 3 pre-edit states survive: undoing 3 times from v6
        // reaches v3, and the 4th undo is empty.
        var current = scene("v6")
        val restored = mutableListOf<String>()
        repeat(3) {
            current = history.undo(current) ?: return@repeat
            restored.add(current.layers.single().text)
        }
        assertEquals(listOf("v5", "v4", "v3"), restored)
        assertFalse("oldest (v1, v2) evicted", history.canUndo())
    }

    @Test
    fun clearDropsEverything() {
        val history = SceneUndoRedo()
        history.commit(scene("v1"))
        history.undo(scene("v2"))
        assertTrue(history.canRedo())
        history.clear()
        assertFalse(history.canUndo())
        assertFalse(history.canRedo())
        assertNull(history.redo(scene("v2")))
    }

    @Test
    fun repeatedCommitsOfIdenticalStatesStillRoundTrip() {
        val history = SceneUndoRedo()
        val state = scene("same")
        history.commit(state)
        history.commit(state)
        var current = scene("same")
        assertEquals("same", history.undo(current)!!.layers.single().text)
        assertEquals("same", history.undo(current)!!.layers.single().text)
    }
}
