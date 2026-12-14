package com.jubersaleem.mobilegamingstreamer.capture
class OutputGlProgram(oes:Boolean = true) {
    fun build() = true
    fun draw(texture:Int, matrix:FloatArray, a:Float, b:Float, c:Float, d:Float,
        width:Int, height:Int, x:Int, y:Int, w:Int, h:Int) {}
    fun release() {}
}
fun awaitWorkerExit(t:Thread) { t.join() }
