package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OutputOrientationContractTest {
    @Test fun rejectsSwappedEncoderPixelsAndRotationMetadataShortcut() {
        assertNull(OutputOrientationContract.mismatch(1920,1080,1920,1080))
        assertNull(OutputOrientationContract.mismatch(1080,1920,1080,1920))
        assertNotNull(OutputOrientationContract.mismatch(1920,1080,1080,1920))
        assertNotNull(OutputOrientationContract.mismatch(1920,1080,1080,1920,90))
        assertNotNull(OutputOrientationContract.mismatch(1920,1080,1920,1080,90))
        assertNotNull(OutputOrientationContract.mismatch(1920,1080,0,0))
    }
    @Test fun persistedProfilesSelectionRoutingAndWirePlanKeepEachOrientation() {
        for (reverse in listOf(false,true)) {
            val youtube=DestinationProfile(orientation=if(reverse) OutputOrientation.PORTRAIT else OutputOrientation.LANDSCAPE,quality="1080p")
            val rtmp=youtube.copy(orientation=if(reverse) OutputOrientation.LANDSCAPE else OutputOrientation.PORTRAIT)
            val saved=DestinationProfileCodec.decode(DestinationProfileCodec.encode(mapOf("youtube" to youtube,"rtmp" to rtmp)))
            for (mode in StreamingMode.entries) {
                val selected=StreamingProfileSelector.selectAll(saved.map { (id,p) -> StreamRequest(id,id,p) },mode,DeviceEncoderEvidence(false,emptyList()))
                val requests=selected.selections.map { DestinationRouting.Requested(it.destinationId,it.label,it.selected!!,true) }
                val routed=DestinationRouting.route(requests,capabilityProbe={true})
                assertTrue(routed.usesIndependentPipelines)
                val plan=DestinationPlanCodec.build(routed.bound.map {
                    DestinationPlanCodec.BoundOutput(it.destinationId,it.profile,true,"rtmp://example.test/live/${it.destinationId}")
                })
                val decoded=DestinationPlanCodec.decode(DestinationPlanCodec.encode(plan))!!
                assertEquals(2,decoded.pipelineEntries.size)
                for (entry in decoded.pipelineEntries) {
                    val expected=saved.getValue(entry.destinationId).orientation
                    assertEquals(expected,entry.toProfile().orientation)
                    val (w,h)=entry.dimensions()
                    assertEquals(expected==OutputOrientation.LANDSCAPE,w>h)
                }
            }
        }
    }
}
