package com.jubersaleem.mobilegamingstreamer.diagnostics

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith

/** Real Android private storage. Never triggers an actual process crash. */
@RunWith(AndroidJUnit4::class)
class StreamIncidentTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    @Before fun reset() { CrashCapture.clearLocalHistory(context) }
    @After fun cleanup() { CrashCapture.clearLocalHistory(context) }

    @Test fun streamReportPersistsRedactedAndClears() {
        CrashCapture.streamIncident(context,
            "secondary_failed RTMPS://host/private-key\nBearer private-token\npassword=private-password")
        val report = requireNotNull(CrashCapture.pendingReport(context))
        assertTrue(report.contains("critical stream report"))
        assertFalse(report.contains("private-"))
        assertTrue(report.contains("secondary_failed"))
        CrashCapture.clearReport(context)
        assertNull(CrashCapture.pendingReport(context))
    }

    @Test fun oversizedIncidentIsBoundedAndLatestWins() {
        CrashCapture.streamIncident(context, "x".repeat(100_000))
        assertTrue(requireNotNull(CrashCapture.pendingReport(context)).length < 49_000)
        CrashCapture.streamIncident(context, "latest incident")
        assertTrue(requireNotNull(CrashCapture.pendingReport(context)).contains("latest incident"))
    }

    @Test fun crashTakesPriorityOverStreamIncident() {
        context.getSharedPreferences(CrashCapture.PREFS, Context.MODE_PRIVATE).edit()
            .putString("pending_crash_report_v1", "test crash report").commit()
        CrashCapture.streamIncident(context, "stream failure")
        assertEquals("test crash report", CrashCapture.pendingReport(context))
    }
}
