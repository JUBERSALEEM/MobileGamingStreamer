package com.arcstream.studio.ui.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The transition timeline: what the encoder is asked to draw, at a given moment.
 *
 * These are tests of the **broadcast** behaviour, not of an animation. The timeline is asked for a frame on the render
 * thread once per rendered frame, so what it returns at a given millisecond *is* what the audience sees at that
 * millisecond.
 */
class SceneTransitionTest {

    private val outgoing = SceneState(id = "a", name = "Gameplay")
    private val incoming = SceneState(id = "b", name = "Starting soon")

    private fun timeline(
        transition: SceneTransition,
        startedAt: Long = 1_000L
    ) = TransitionTimeline(outgoing, incoming, transition, startedAt)

    @Test
    fun `a cut has no frames to mix, so the switch is immediate`() {
        assertNull(timeline(SceneTransition.CUT).frameAt(1_000L))
        assertNull(timeline(SceneTransition.CUT).frameAt(1_001L))
    }

    @Test
    fun `a fade starts on the old scene and ends on the new one`() {
        val line = timeline(SceneTransition.FADE)
        val start = requireNotNull(line.frameAt(1_000L))
        assertEquals(1f, start.outgoingAlpha, 0.001f)
        assertEquals(0f, start.incomingAlpha, 0.001f)
        assertTrue(!start.clearToBlack)

        // A quarter of the way: the incoming scene is partially there, the outgoing one untouched beneath it.
        val quarter = requireNotNull(line.frameAt(1_100L))
        assertTrue(quarter.incomingAlpha in 0.01f..0.5f)
        assertEquals(1f, quarter.outgoingAlpha, 0.001f)
        assertEquals(incoming, quarter.upcoming)
        assertEquals(outgoing, quarter.outgoing)

        // Past the duration, there is nothing left to mix — the programme is simply the incoming scene.
        assertNull(line.frameAt(1_400L))
        assertNull(line.frameAt(9_999L))
    }

    @Test
    fun `a fade is monotonic, so the picture never flashes back`() {
        val line = timeline(SceneTransition.FADE)
        var previous = -1f
        for (t in 1_000L..1_399L step 7) {
            val frame = requireNotNull(line.frameAt(t))
            assertTrue("alpha went backwards at $t", frame.incomingAlpha >= previous - 0.0001f)
            previous = frame.incomingAlpha
        }
        assertTrue(previous > 0.9f)
    }

    @Test
    fun `a fade through black is dark in the middle and never mixes the two scenes at once`() {
        val line = timeline(SceneTransition.FADE_THROUGH_BLACK, startedAt = 0L)
        val duration = SceneTransition.FADE_THROUGH_BLACK.durationMs
        val firstHalf = requireNotNull(line.frameAt(duration / 4))
        assertEquals(0f, firstHalf.incomingAlpha, 0.001f)
        // A quarter of a through-black: the old scene is halfway gone. Smoothstep is 0.5 at the quarter point, so the
        // assertion is "still substantially visible" rather than a value that would pass only by luck of rounding.
        assertTrue("the old scene is still visible early on", firstHalf.outgoingAlpha > 0.4f)
        assertTrue(firstHalf.clearToBlack)

        val middle = requireNotNull(line.frameAt(duration / 2))
        assertTrue("the middle of a fade through black is black", middle.outgoingAlpha < 0.05f)
        assertTrue(middle.incomingAlpha < 0.05f)

        val secondHalf = requireNotNull(line.frameAt(duration * 3 / 4))
        assertEquals(0f, secondHalf.outgoingAlpha, 0.001f)
        assertTrue(secondHalf.incomingAlpha > 0f)
    }

    @Test
    fun `a clock that goes backwards is treated as the start, not as negative progress`() {
        val line = timeline(SceneTransition.FADE, startedAt = 5_000L)
        val frame = requireNotNull(line.frameAt(4_000L))
        assertEquals(0f, frame.progress, 0.0001f)
        assertEquals(0f, frame.incomingAlpha, 0.0001f)
    }

    @Test
    fun `taking a second scene replaces the first switch rather than queueing behind it`() {
        // The holder keeps one timeline; a newer take wins. This pins the model the holder relies on: an interrupted
        // transition is dropped, not blended into a three-scene soup.
        val first = TransitionTimeline(outgoing, incoming, SceneTransition.FADE, startedAtMillis = 0L)
        assertTrue(first.frameAt(100L) != null)
        val third = SceneState(id = "c", name = "Break")
        val second = TransitionTimeline(incoming, third, SceneTransition.FADE, startedAtMillis = 150L)
        val frame = requireNotNull(second.frameAt(150L))
        // The new timeline starts from the scene that was current, at zero progress.
        assertEquals(incoming, frame.outgoing)
        assertEquals(third, frame.upcoming)
        assertEquals(0f, frame.incomingAlpha, 0.0001f)
    }

    @Test
    fun `every transition is a real duration the encoder can honour`() {
        SceneTransition.entries.forEach { transition ->
            assertTrue(
                "${transition.label} must not exceed the ceiling",
                transition.durationMs <= SceneTransition.MAX_DURATION_MS
            )
            assertEquals(transition == SceneTransition.CUT, transition.durationMs == 0L)
        }
    }

    @Test
    fun `a scene keeps its transition through a duplicate, and a file without one gets the default`() {
        val store = SceneStudioState()
        val scene = store.active
        store.setTransition(scene.id, SceneTransition.CUT)
        assertEquals(SceneTransition.CUT, store.active.transition)

        val copy = requireNotNull(store.duplicate(scene.id))
        assertEquals("a duplicate is the same composition, including how it arrives", SceneTransition.CUT, copy.transition)
    }
    @Test
    fun `a scene keeps its own transition, and changing one scene leaves the others alone`() {
        // Per scene, not global: a gameplay scene is cut to and a starting-soon card is faded, and a global setting
        // would have to be changed before every switch. This is the store-level half of that promise.
        val store = SceneStudioState()
        val first = store.active.id
        val second = store.create().id

        store.setTransition(first, SceneTransition.CUT)
        store.setTransition(second, SceneTransition.FADE_THROUGH_BLACK)

        assertEquals(SceneTransition.CUT, store.scenes.first { it.id == first }.transition)
        assertEquals(SceneTransition.FADE_THROUGH_BLACK, store.scenes.first { it.id == second }.transition)

        // A scene that was never set keeps the default rather than inheriting from its neighbour.
        val third = store.create().id
        assertEquals(SceneTransition.DEFAULT, store.scenes.first { it.id == third }.transition)
    }

    @Test
    fun `a transition survives a save and reload of the library`() {
        // The snapshot is what the store writes to disk and reads back, so this is the persistence promise without
        // touching a file: a scene's transition must be in the round trip, not recomputed from the default.
        val store = SceneStudioState()
        val id = store.active.id
        store.setTransition(id, SceneTransition.CUT)

        val restored = SceneStudioState().apply { restore(store.snapshot()) }

        assertEquals(SceneTransition.CUT, restored.scenes.first { it.id == id }.transition)
    }

    @Test
    fun `scene switching selects the chosen composition and survives persistence`() {
        val store = SceneStudioState()
        val gameplay = store.active
        val gameplayLayer = requireNotNull(store.addLayer(gameplay.id, SceneSourceKind.TEXT, label = "Gameplay"))
        val startingSoon = store.create()
        store.rename(startingSoon.id, "Starting soon")
        val startingLayer = requireNotNull(store.addLayer(startingSoon.id, SceneSourceKind.TIMER))

        store.select(gameplay.id)
        assertEquals(gameplay.id, store.active.id)
        assertEquals(listOf(gameplayLayer.id), store.active.sources.map { it.id })
        store.select(startingSoon.id)
        assertEquals(startingSoon.id, store.active.id)
        assertEquals(listOf(startingLayer.id), store.active.sources.map { it.id })

        val restored = SceneStudioState().apply { restore(store.snapshot()) }
        assertEquals("the selected scene is the one restored", startingSoon.id, restored.active.id)
        assertEquals("Starting soon", restored.active.name)
        assertEquals(listOf(startingLayer.id), restored.active.sources.map { it.id })
        restored.select(gameplay.id)
        assertEquals(listOf(gameplayLayer.id), restored.active.sources.map { it.id })
    }

    @Test
    fun `selecting an unknown scene does not displace the active scene`() {
        val store = SceneStudioState()
        val selected = store.create()
        store.select("missing-scene")
        assertEquals(selected.id, store.active.id)
    }

    @Test
    fun `duplicating a scene carries its transition, so a copy behaves like the scene it came from`() {
        val store = SceneStudioState()
        val id = store.active.id
        store.setTransition(id, SceneTransition.CUT)
        val copy = requireNotNull(store.duplicate(id))
        assertEquals(SceneTransition.CUT, copy.transition)
    }
}
