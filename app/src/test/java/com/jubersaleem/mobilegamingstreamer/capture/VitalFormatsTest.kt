package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Test

/** N6 vitals-wording pins: units on facts, ≈ on estimates, never a guess. */
class VitalFormatsTest {
    @Test fun bytesUseTheRightUnit() {
        assertEquals("1.5 GB", VitalFormats.bytesLabel(1_610_612_736L))
        assertEquals("512 MB", VitalFormats.bytesLabel(512L * 1024L * 1024L))
        assertEquals("—", VitalFormats.bytesLabel(-1L))
    }

    @Test fun thermalMapsKnownStatuses() {
        assertEquals("Nominal", VitalFormats.thermalLabel(0))
        assertEquals("Moderate", VitalFormats.thermalLabel(2))
        assertEquals("Shutdown", VitalFormats.thermalLabel(6))
        assertEquals("Unknown", VitalFormats.thermalLabel(99))
    }

    @Test fun batteryHandlesAbsentSensors() {
        assertEquals("36.5 °C", VitalFormats.batteryTempLabel(365))
        assertEquals(VitalFormats.UNAVAILABLE, VitalFormats.batteryTempLabel(0))
        assertEquals(VitalFormats.UNAVAILABLE, VitalFormats.batteryTempLabel(null))
        assertEquals("82%", VitalFormats.batteryLevelLabel(82))
        assertEquals(VitalFormats.UNAVAILABLE, VitalFormats.batteryLevelLabel(101))
    }

    @Test fun cpuIsAlwaysAnEstimate() {
        assertEquals("≈12%", VitalFormats.cpuLabel(12.7))
        assertEquals(VitalFormats.UNAVAILABLE, VitalFormats.cpuLabel(null))
        assertEquals(VitalFormats.UNAVAILABLE, VitalFormats.cpuLabel(Double.NaN))
    }
}
