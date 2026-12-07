package com.jubersaleem.mobilegamingstreamer.capture

import android.graphics.SurfaceTexture
import android.opengl.*
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class IsolatedEncoderSurfaceTest {
    @Test fun fencedPixelsAndBlockedPresentationDoNotStopSiblingOrProducer() {
        val d=EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);val v=IntArray(2)
        assertTrue(EGL14.eglInitialize(d,v,0,v,1))
        val c=arrayOfNulls<EGLConfig>(1);val n=IntArray(1)
        assertTrue(EGL14.eglChooseConfig(d,intArrayOf(EGL14.EGL_SURFACE_TYPE,EGL14.EGL_PBUFFER_BIT or EGL14.EGL_WINDOW_BIT,
            EGL14.EGL_RENDERABLE_TYPE,EGL14.EGL_OPENGL_ES2_BIT,EGL14.EGL_RED_SIZE,8,EGL14.EGL_GREEN_SIZE,8,
            EGL14.EGL_BLUE_SIZE,8,EGL14.EGL_ALPHA_SIZE,8,EGL14.EGL_NONE),0,c,0,1,n,0))
        val config=checkNotNull(c[0]);val ctx=EGL14.eglCreateContext(d,config,EGL14.EGL_NO_CONTEXT,intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION,2,EGL14.EGL_NONE),0)
        val scratch=EGL14.eglCreatePbufferSurface(d,config,intArrayOf(EGL14.EGL_WIDTH,32,EGL14.EGL_HEIGHT,32,EGL14.EGL_NONE),0)
        assertTrue(EGL14.eglMakeCurrent(d,scratch,scratch,ctx))
        val events=HandlerThread("phase48-native-test-events").also { it.start() }
        data class Target(val texture:Int,val consumer:SurfaceTexture,val surface:Surface,val window:EGLSurface,val frame:CountDownLatch)
        fun target():Target {
            val names=IntArray(1);GLES20.glGenTextures(1,names,0)
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,names[0])
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_MIN_FILTER,GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_MAG_FILTER,GLES20.GL_LINEAR)
            val consumer=SurfaceTexture(names[0]).apply { setDefaultBufferSize(32,32) }
            val frame=CountDownLatch(1)
            consumer.setOnFrameAvailableListener({frame.countDown()},Handler(events.looper))
            val surface=Surface(consumer)
            val window=EGL14.eglCreateWindowSurface(d,config,surface,intArrayOf(EGL14.EGL_NONE),0)
            check(window!=EGL14.EGL_NO_SURFACE)
            return Target(names[0],consumer,surface,window,frame)
        }
        val a=target();val b=target();val sampled=OutputGlProgram().also { assertTrue(it.build()) }
        val blocked=CountDownLatch(1);val unblock=CountDownLatch(1);val healthy=CountDownLatch(1);val healthyNext=CountDownLatch(1)
        val fastPresentedPts=java.util.concurrent.CopyOnWriteArrayList<Long>()
        val slowPresentedPts=java.util.concurrent.CopyOnWriteArrayList<Long>()
        val error=AtomicReference<String?>(null)
        val slow=IsolatedEncoderSurface(d,config,ctx,a.window,32,32,{pts->slowPresentedPts.add(pts);blocked.countDown();unblock.await()},{error.set("slow worker failed")})
        val fast=IsolatedEncoderSurface(d,config,ctx,b.window,32,32,{pts->
            fastPresentedPts.add(pts)
            if (pts == 1L) healthy.countDown()
            if (pts == 4L) healthyNext.countDown()
        },{error.set("fast worker failed")})
        fun draw(red:Boolean):Boolean { GLES20.glClearColor(if(red)1f else 0f,if(red)0f else 1f,0f,1f);GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);return true }
        fun verify(target:Target,red:Boolean) {
            assertTrue(target.frame.await(3,TimeUnit.SECONDS))
            target.consumer.updateTexImage();val matrix=FloatArray(16);target.consumer.getTransformMatrix(matrix)
            sampled.draw(target.texture,matrix,0f,0f,1f,1f,32,32,0,0,32,32)
            val p=ByteBuffer.allocateDirect(4);GLES20.glReadPixels(16,16,1,1,GLES20.GL_RGBA,GLES20.GL_UNSIGNED_BYTE,p)
            assertTrue("Shared slot pixels corrupted",(p.get(if(red)0 else 1).toInt() and 255)>245)
        }
        try {
            assertTrue(slow.submit(1) { draw(true) });assertTrue(blocked.await(3,TimeUnit.SECONDS))
            assertTrue(slow.submit(2) { draw(true) });assertFalse(slow.submit(3) { fail("Saturated output rendered");true })
            assertTrue(fast.submit(1) { draw(false) });assertTrue(healthy.await(3,TimeUnit.SECONDS))
            assertEquals(ctx,EGL14.eglGetCurrentContext());assertNull(error.get())
            verify(a,true);verify(b,false)
            // Stale capture provenance and non-monotonic timestamps are drained without presentation,
            // while subsequent fresh monotonic frames on the healthy sibling continue to present.
            val staleCapturedAtNs = System.nanoTime() - OutputFrameMailbox.MAX_AGE_NS - 50_000_000L
            assertTrue(fast.submit(2, staleCapturedAtNs) { draw(true) })
            assertTrue(fast.submit(1) { draw(true) })
            // Wait briefly if mailbox is full from the two drained frames, then submit fresh frame 4.
            var submittedFresh4 = false
            val deadlineNs = System.nanoTime() + TimeUnit.SECONDS.toNanos(3)
            while (!submittedFresh4 && System.nanoTime() < deadlineNs) {
                submittedFresh4 = fast.submit(4) { draw(false) }
                if (!submittedFresh4) Thread.sleep(10)
            }
            assertTrue(submittedFresh4)
            assertTrue(healthyNext.await(3,TimeUnit.SECONDS))
            assertEquals(listOf(1L, 4L), fastPresentedPts.toList())
            assertEquals(2L, fast.presentedFrames())
            // Pending old-configuration content is invalidated before the consumer resumes.
            slow.invalidate();slow.retireProducer();fast.retireProducer();unblock.countDown()
            slow.awaitCompletion();fast.awaitCompletion();assertNull(error.get())
            assertEquals(listOf(1L), slowPresentedPts.toList())
            assertEquals(1L, slow.presentedFrames())
            assertFalse(slow.submit(5) { draw(true) })
        } finally {
            slow.retireProducer();fast.retireProducer();unblock.countDown()
            slow.awaitCompletion();fast.awaitCompletion()
            sampled.release()
            for (target in listOf(a,b)) { target.consumer.setOnFrameAvailableListener(null);target.surface.release();target.consumer.release();GLES20.glDeleteTextures(1,intArrayOf(target.texture),0) }
            events.quitSafely();events.join()
            EGL14.eglMakeCurrent(d,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroySurface(d,scratch);EGL14.eglDestroyContext(d,ctx);EGL14.eglTerminate(d)
        }
    }
}
