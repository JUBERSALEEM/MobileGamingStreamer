package com.jubersaleem.mobilegamingstreamer.capture

import android.opengl.*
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
        assertTrue(EGL14.eglChooseConfig(d,intArrayOf(EGL14.EGL_SURFACE_TYPE,EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_RENDERABLE_TYPE,EGL14.EGL_OPENGL_ES2_BIT,EGL14.EGL_RED_SIZE,8,EGL14.EGL_GREEN_SIZE,8,
            EGL14.EGL_BLUE_SIZE,8,EGL14.EGL_ALPHA_SIZE,8,EGL14.EGL_NONE),0,c,0,1,n,0))
        val config=checkNotNull(c[0]);val ctx=EGL14.eglCreateContext(d,config,EGL14.EGL_NO_CONTEXT,intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION,2,EGL14.EGL_NONE),0)
        fun buffer()=EGL14.eglCreatePbufferSurface(d,config,intArrayOf(EGL14.EGL_WIDTH,32,EGL14.EGL_HEIGHT,32,EGL14.EGL_NONE),0)
        val scratch=buffer();assertTrue(EGL14.eglMakeCurrent(d,scratch,scratch,ctx))
        val blocked=CountDownLatch(1);val unblock=CountDownLatch(1);val healthy=CountDownLatch(1)
        val error=AtomicReference<String?>(null)
        fun verify(red:Boolean) {
            val p=ByteBuffer.allocateDirect(4);GLES20.glReadPixels(16,16,1,1,GLES20.GL_RGBA,GLES20.GL_UNSIGNED_BYTE,p)
            if ((p.get(if(red)0 else 1).toInt() and 255)<245) error.set("Shared slot pixels corrupted")
        }
        val slow=IsolatedEncoderSurface(d,config,ctx,buffer(),32,32,{verify(true);blocked.countDown();unblock.await()},{error.set("slow worker failed")})
        val fast=IsolatedEncoderSurface(d,config,ctx,buffer(),32,32,{verify(false);healthy.countDown()},{error.set("fast worker failed")})
        fun draw(red:Boolean):Boolean { GLES20.glClearColor(if(red)1f else 0f,if(red)0f else 1f,0f,1f);GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);return true }
        try {
            assertTrue(slow.submit(1) { draw(true) });assertTrue(blocked.await(3,TimeUnit.SECONDS))
            assertTrue(slow.submit(2) { draw(true) });assertFalse(slow.submit(3) { fail("Saturated output rendered");true })
            assertTrue(fast.submit(1) { draw(false) });assertTrue(healthy.await(3,TimeUnit.SECONDS))
            assertEquals(ctx,EGL14.eglGetCurrentContext());assertNull(error.get())
            // Pending old-configuration content is invalidated before it can resume.
            slow.invalidate();slow.retireProducer();fast.retireProducer();unblock.countDown()
            slow.awaitCompletion();fast.awaitCompletion();assertNull(error.get())
        } finally {
            slow.retireProducer();fast.retireProducer()
            unblock.countDown()
            slow.awaitCompletion();fast.awaitCompletion()
            EGL14.eglMakeCurrent(d,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroySurface(d,scratch);EGL14.eglDestroyContext(d,ctx);EGL14.eglTerminate(d)
        }
    }
}
