package com.jubersaleem.mobilegamingstreamer.chat

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * L4b chat-isolation pin: the whole chat stack (providers, bus,
 * overlay, status panel) runs in the single app process — no
 * `android:process` split, no cross-service conduit. [ChatBus]
 * documents same-process snapshots; this test pins the manifest
 * half of that contract (the bus is an object, so a second process
 * would silently fork state — this failure mode must stay
 * impossible, not merely unlikely).
 */
class ChatIsolationStructureTest {

    private fun manifest(): File {
        val candidates = listOf(
            File("app/src/main/AndroidManifest.xml"),
            File("src/main/AndroidManifest.xml")
        )
        return candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("AndroidManifest.xml not found (tried ${candidates.map { it.path }})")
    }

    @Test
    fun manifestKeepsSingleProcess() {
        val xml = manifest().readText()
        assertTrue("manifest must declare the overlay service", xml.contains("FloatingControlService"))
        assertTrue("manifest must declare the RTMP service", xml.contains("RtmpBroadcastService"))
        assertFalse(
            "chat isolation violated: android:process splits state across processes",
            xml.contains("android:process")
        )
    }

    @Test
    fun youTubeAuthActivityStaysPrivate() {
        // The OAuth activity takes explicit intents only (not
        // exported, no intent-filter): no other app can inject a
        // grant or harvest the consent result.
        val xml = manifest().readText()
        val start = xml.indexOf("YouTubeAuthActivity")
        assertTrue("manifest must declare YouTubeAuthActivity", start >= 0)
        val openTag = xml.lastIndexOf("<activity", start)
        assertTrue("YouTubeAuthActivity must sit in an <activity> entry", openTag >= 0)
        val closeTag = xml.indexOf("</activity>", start)
        val selfClose = xml.indexOf("/>", start)
        val end = if (closeTag >= 0 && closeTag < selfClose) {
            closeTag
        } else {
            selfClose
        }
        assertTrue("YouTubeAuthActivity entry must terminate", end > start)
        val entry = xml.substring(openTag, end)
        assertTrue("YouTubeAuthActivity must not be exported", entry.contains("android:exported=\"false\""))
        assertFalse("YouTubeAuthActivity must have no intent-filter", entry.contains("intent-filter"))
    }
}
