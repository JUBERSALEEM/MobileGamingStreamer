package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Test

class CaptureTextureTransformTest {
    private fun identity() = FloatArray(16).apply { this[0]=1f; this[5]=1f; this[10]=1f; this[15]=1f }
    private fun point(matrix: FloatArray, u: Float, v: Float) =
        (matrix[0]*u + matrix[4]*v + matrix[12]) to (matrix[1]*u + matrix[5]*v + matrix[13])
    @Test fun identityPreservesOutputCrop() {
        val out=FloatArray(16)
        CaptureTextureTransform.compose(out,identity(),0.25f,0.125f,0.5f,0.75f)
        assertEquals(0.25f to 0.125f,point(out,0f,0f))
        assertEquals(0.75f to 0.875f,point(out,1f,1f))
    }
    @Test fun producerVerticalFlipIsAppliedAfterCrop() {
        val producer=identity().apply { this[5]=-1f; this[13]=1f }
        val out=FloatArray(16)
        CaptureTextureTransform.compose(out,producer,0.25f,0.125f,0.5f,0.75f)
        assertEquals(0.25f to 0.875f,point(out,0f,0f))
        assertEquals(0.75f to 0.125f,point(out,1f,1f))
    }
    @Test fun producerQuarterTurnPreservesDifferentOutputCrops() {
        val producer=identity().apply { this[0]=0f; this[1]=1f; this[4]=-1f; this[5]=0f; this[12]=1f }
        val portrait=FloatArray(16)
        val landscape=FloatArray(16)
        CaptureTextureTransform.compose(portrait,producer,0.25f,0f,0.5f,1f)
        CaptureTextureTransform.compose(landscape,producer,0f,0f,1f,1f)
        assertEquals(1f to 0.25f,point(portrait,0f,0f))
        assertEquals(0f to 0.75f,point(portrait,1f,1f))
        assertEquals(0f to 1f,point(landscape,1f,1f))
        assertEquals(0f,producer[0],0f)
    }
}
