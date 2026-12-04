package com.jubersaleem.mobilegamingstreamer.scene

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import com.arcstream.studio.engine.BroadcastSceneHolder
import com.arcstream.studio.ui.model.*
import com.jubersaleem.mobilegamingstreamer.destinations.*
import org.junit.After
import org.junit.Before
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReferenceProgrammeAssignmentTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private lateinit var original: SceneStore.Snapshot
    private val wide = SceneState("wide", "YouTube layout", SceneAspect.HORIZONTAL,
        sources = listOf(SceneLayer("w", "Wide content", SceneSourceKind.TEXT, 0f, 0f, 1f, 1f)))
    private val tall = SceneState("tall", "Portrait layout", SceneAspect.VERTICAL,
        sources = listOf(SceneLayer("t", "Tall content", SceneSourceKind.TEXT, 0f, 0f, 1f, 1f)))
    @Before fun setUp() {
        ReferenceScenes.endProgramme()
        val library = ReferenceScenes.library(context)
        original = library.snapshot()
        library.restore(SceneStore.Snapshot(listOf(wide, tall), "wide", 2, 2))
    }
    @After fun tearDown() {
        ReferenceScenes.endProgramme()
        ReferenceScenes.library(context).restore(original)
    }
    @Test fun eachOutputGetsItsAssignedSceneAndDraftSelectionCannotReplaceIt() {
        val profiles = listOf(DestinationProfile(sceneId = "wide"),
            DestinationProfile(orientation = OutputOrientation.PORTRAIT, sceneId = "tall"))
        assertNull(ReferenceScenes.assignmentProblem(context, listOf("YouTube" to profiles[0], "RTMP" to profiles[1])))
        ReferenceScenes.beginProgrammes(context, profiles)
        ReferenceScenes.library(context).select("tall")
        ReferenceScenes.library(context).rename("wide", "Edited draft")
        assertEquals("YouTube layout", ReferenceScenes.programme("wide").name)
        assertEquals("Portrait layout", ReferenceScenes.programme("tall").name)
        assertEquals(setOf("wide", "tall"), BroadcastSceneHolder.outputScenes.map { it.id }.toSet())
        ReferenceScenes.beginProgrammes(context, profiles)
        assertEquals("YouTube layout", ReferenceScenes.programme("wide").name)
    }
    @Test fun deletedOrWrongOrientationAssignmentsAreNamedAndBlocked() {
        assertTrue(ReferenceScenes.assignmentProblem(context,
            listOf("YouTube" to DestinationProfile(sceneId = "missing")))!!.contains("YouTube"))
        assertTrue(ReferenceScenes.assignmentProblem(context,
            listOf("Portrait RTMP" to DestinationProfile(orientation = OutputOrientation.PORTRAIT, sceneId = "wide")))!!.contains("portrait"))
    }
    @Test fun compatibleTakeUpdatesOnlyItsAssignedOutputAndStopClearsAllProgrammes() {
        ReferenceScenes.beginProgrammes(context, listOf(DestinationProfile(sceneId = "wide"),
            DestinationProfile(orientation = OutputOrientation.PORTRAIT, sceneId = "tall")))
        assertTrue(ReferenceScenes.take(tall.copy(name = "Updated portrait")))
        assertEquals("Updated portrait", ReferenceScenes.programme("tall").name)
        assertEquals("YouTube layout", ReferenceScenes.programme("wide").name)
        assertFalse(ReferenceScenes.take(tall.copy(id = "unassigned")))
        ReferenceScenes.endProgramme()
        assertTrue(BroadcastSceneHolder.outputScenes.isEmpty())
    }
    @Test fun finalConfirmationFreezesSceneBeforeAsyncProvisioningButDoesNotStartProgramme() {
        val profiles = listOf(DestinationProfile(sceneId = "wide"))
        ReferenceScenes.freezeReviewedScenes(context, profiles)
        assertNull(BroadcastSceneHolder.programme)
        ReferenceScenes.library(context).rename("wide", "Newer unconfirmed draft")
        ReferenceScenes.beginProgrammes(context, profiles)
        assertEquals("YouTube layout", ReferenceScenes.programme("wide").name)
    }

}
