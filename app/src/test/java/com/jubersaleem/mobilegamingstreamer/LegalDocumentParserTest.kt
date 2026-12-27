package com.jubersaleem.mobilegamingstreamer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LegalDocumentParserTest {
    @Test fun termsParseIntoTenOrderedSections() {
        val doc = parseLegalDocument(TermsText)
        assertEquals("20 November 2026", doc.lastUpdated)
        assertEquals((1..10).toList(), doc.sections.map { it.number })
        assertEquals("About the app", doc.sections.first().title)
        assertEquals("Contact", doc.sections.last().title)
        assertTrue(doc.sections.all { it.body.isNotBlank() })
    }

    @Test fun privacyParseIntoTenOrderedSections() {
        val doc = parseLegalDocument(PrivacyText)
        assertEquals("15 December 2026", doc.lastUpdated)
        assertEquals((1..10).toList(), doc.sections.map { it.number })
        assertEquals("Information handled by the app", doc.sections.first().title)
        assertEquals("Contact", doc.sections.last().title)
        assertTrue(doc.sections[3].body.contains("RECORD_AUDIO"))
    }

    @Test fun preambleAndUntitledBodyStayReadable() {
        val doc = parseLegalDocument("Intro line\n\n1. First\nBody A\n\n2. Second\nBody B\n")
        assertEquals(null, doc.lastUpdated)
        assertNotNull(doc.preamble)
        assertTrue(doc.preamble.contains("Intro line"))
        assertEquals(listOf("First", "Second"), doc.sections.map { it.title })
        assertEquals("Body A", doc.sections[0].body)
        assertEquals("Body B", doc.sections[1].body)
        val plain = parseLegalDocument("No numbered headings here.")
        assertTrue(plain.sections.isEmpty())
        assertEquals("No numbered headings here.", plain.preamble)
    }

    @Test fun globalMotionConfigRespectsSwitchAndSpeed() {
        val off = MgsMotionConfig(enabled = false, pattern = MgsMotionPattern.SPRING, speed = 1.5f)
        assertEquals(0, off.duration(240))
        val calm = MgsMotionConfig(enabled = true, pattern = MgsMotionPattern.CALM, speed = 1f)
        assertEquals(240, calm.duration(240))
        val fast = calm.copy(speed = 1.5f)
        assertEquals(160, fast.duration(240))
        val slow = calm.copy(speed = 0.75f)
        assertEquals(320, slow.duration(240))
        assertEquals(6, MgsMotionPattern.entries.size)
    }
}
