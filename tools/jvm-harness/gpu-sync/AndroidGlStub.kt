package android.opengl

import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
class EGLDisplay
class EGLConfig
class EGLContext
class EGLSurface
class EGLSync
object FakeGl {
    val creates = AtomicInteger(); val flushes = AtomicInteger(); val swaps = AtomicInteger()
    val clientWaits = AtomicInteger(); val serverWaits = AtomicInteger(); val destroyed = AtomicInteger()
    val successfulDestroys = java.util.concurrent.ConcurrentHashMap<EGLSync, AtomicInteger>()
    val failServer = AtomicInteger(); val failMakeCurrent = AtomicInteger(); val deletedTextures = AtomicInteger(); val deletedContexts = AtomicInteger(); val failDestroy = AtomicInteger()
    val failClient = AtomicInteger(); val failCreate = AtomicInteger(); val finishes = AtomicInteger(); var swapped = CountDownLatch(1); var waited = CountDownLatch(1)
    fun reset() { creates.set(0); flushes.set(0); swaps.set(0); clientWaits.set(0); serverWaits.set(0); destroyed.set(0); failClient.set(0); failCreate.set(0); failDestroy.set(0); failServer.set(0); failMakeCurrent.set(0); successfulDestroys.clear(); deletedTextures.set(0); deletedContexts.set(0); finishes.set(0); swapped = CountDownLatch(1); waited = CountDownLatch(1) }
}
object EGL14 {
    const val EGL_NONE = 12344; const val EGL_CONTEXT_CLIENT_VERSION = 12440
    val EGL_NO_CONTEXT = EGLContext(); val EGL_NO_SURFACE = EGLSurface()
    fun eglCreateContext(d:EGLDisplay,c:EGLConfig,p:EGLContext,a:IntArray,o:Int) = EGLContext()
    fun eglMakeCurrent(d:EGLDisplay,a:EGLSurface,b:EGLSurface,c:EGLContext):Boolean = FakeGl.failMakeCurrent.getAndSet(0) == 0
    fun eglSwapBuffers(d:EGLDisplay,w:EGLSurface):Boolean { FakeGl.swaps.incrementAndGet(); FakeGl.swapped.countDown(); return true }
    fun eglDestroySurface(d:EGLDisplay,w:EGLSurface) = true
    fun eglDestroyContext(d:EGLDisplay,c:EGLContext):Boolean { FakeGl.deletedContexts.incrementAndGet(); return true }
}
object EGL15 {
    const val EGL_SYNC_FENCE = 12537; const val EGL_CONDITION_SATISFIED = 12534
    const val EGL_TIMEOUT_EXPIRED = 12533; const val EGL_FOREVER = Long.MAX_VALUE
    val EGL_NO_SYNC = EGLSync()
    fun eglCreateSync(d:EGLDisplay,k:Int,a:LongArray,o:Int):EGLSync { FakeGl.creates.incrementAndGet(); return if (FakeGl.failCreate.getAndSet(0) == 1) EGL_NO_SYNC else EGLSync() }
    fun eglClientWaitSync(d:EGLDisplay,s:EGLSync,f:Int,t:Long):Int {
        FakeGl.clientWaits.incrementAndGet(); FakeGl.waited.countDown()
        return when (FakeGl.failClient.get()) { 1 -> { FakeGl.failClient.set(0); 0 }; 2 -> 0; else -> EGL_CONDITION_SATISFIED }
    }
    fun eglWaitSync(d:EGLDisplay,s:EGLSync,f:Int):Boolean { FakeGl.serverWaits.incrementAndGet(); return FakeGl.failServer.getAndSet(0) == 0 }
    fun eglDestroySync(d:EGLDisplay,s:EGLSync):Boolean { FakeGl.destroyed.incrementAndGet(); if (FakeGl.failDestroy.get() != 0) return false; FakeGl.successfulDestroys.computeIfAbsent(s) { AtomicInteger() }.incrementAndGet(); return true }
}
object EGLExt { fun eglPresentationTimeANDROID(d:EGLDisplay,w:EGLSurface,p:Long) = true }
object GLES20 {
    const val GL_FRAMEBUFFER=1; const val GL_COLOR_ATTACHMENT0=2; const val GL_TEXTURE_2D=3
    const val GL_FRAMEBUFFER_COMPLETE=4; const val GL_NO_ERROR=0; const val GL_TEXTURE_MIN_FILTER=5
    const val GL_TEXTURE_MAG_FILTER=6; const val GL_LINEAR=7; const val GL_TEXTURE_WRAP_S=8
    const val GL_TEXTURE_WRAP_T=9; const val GL_CLAMP_TO_EDGE=10; const val GL_RGBA=11; const val GL_UNSIGNED_BYTE=12
    fun glGenFramebuffers(n:Int,a:IntArray,o:Int) { repeat(n) { a[o+it] = it+1 } }
    fun glBindFramebuffer(a:Int,b:Int) {} ; fun glFramebufferTexture2D(a:Int,b:Int,c:Int,d:Int,e:Int) {}
    fun glCheckFramebufferStatus(a:Int) = GL_FRAMEBUFFER_COMPLETE
    fun glDeleteFramebuffers(n:Int,a:IntArray,o:Int) {} ; fun glGetError() = GL_NO_ERROR
    fun glFlush() { FakeGl.flushes.incrementAndGet() }; fun glFinish() { FakeGl.finishes.incrementAndGet() }
    fun glGenTextures(n:Int,a:IntArray,o:Int) { repeat(n) { a[o+it] = it+11 } }
    fun glBindTexture(a:Int,b:Int) {}; fun glTexParameteri(a:Int,b:Int,c:Int) {}
    fun glTexImage2D(a:Int,b:Int,c:Int,d:Int,e:Int,f:Int,g:Int,h:Int,i:Any?) {}
    fun glDeleteTextures(n:Int,a:IntArray,o:Int) { FakeGl.deletedTextures.incrementAndGet() }
}
object Matrix { fun setIdentityM(a:FloatArray,o:Int) {} }
