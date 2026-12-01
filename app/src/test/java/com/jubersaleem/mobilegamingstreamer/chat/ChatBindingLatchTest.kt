package com.jubersaleem.mobilegamingstreamer.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The binding must survive being recorded before the manager exists. Each
 * case below is a real ordering the service can produce.
 */
class ChatBindingLatchTest {

    private fun mode(id: String?) = ChatSessionMode.forSession(
        directLeg = true,
        outputUrls = listOf("rtmp://a.rtmp.youtube.com/live2/k"),
        startedWallMs = 1_000L,
        directBroadcastId = id
    )

    @Test
    fun aBindingRecordedBeforeAnyManagerIsReplayedOnCreation() {
        val latch = ChatBindingLatch()
        latch.record(mode("broadcast-1"))
        var applied: ChatSessionMode? = null
        latch.replay { applied = it }
        assertEquals("broadcast-1", applied?.directBroadcastId)
    }

    @Test
    fun theNewestBindingWinsOverEarlierOnes() {
        val latch = ChatBindingLatch()
        latch.record(mode("old"))
        latch.record(mode("new"))
        assertEquals("new", latch.current()?.directBroadcastId)
    }

    @Test
    fun teardownClearsTheBindingSoANewManagerReceivesNothing() {
        val latch = ChatBindingLatch()
        latch.record(mode("broadcast-1"))
        latch.record(null)
        var applied: ChatSessionMode? = mode("sentinel")
        latch.replay { applied = it }
        assertNull(applied)
    }

    @Test
    fun aBindingWithNoBroadcastIdIsStillAValidBinding() {
        val latch = ChatBindingLatch()
        latch.record(mode(null))
        assertNull(latch.current()?.directBroadcastId)
    }

    /** The holder must replay the binding BEFORE publishing the manager. */
    @Test
    fun theHolderReplaysTheBindingBeforePublishingTheManager() {
        val holder = mainSource("chat/ChatAndroidWiring.kt")
        val replay = holder.indexOf("binding.replay { created.bindSessionMode(it) }")
        val publish = holder.indexOf("manager = created")
        assertEquals(true, replay > 0 && publish > replay)
    }
}

/**
 * Read a main-source file, resolving the path from BOTH module layouts:
 * Gradle runs tests with cwd at app/, the JVM harness at the repo root.
 */
private fun mainSource(path: String): String {
    val candidates = listOf(
        java.io.File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/$path"),
        java.io.File("src/main/java/com/jubersaleem/mobilegamingstreamer/$path")
    )
    return candidates.firstOrNull { it.isFile }?.readText()
        ?: throw AssertionError("missing source: $path")
}
