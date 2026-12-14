#!/usr/bin/env python3
"""Compare PCM mixing paths on JVM; no Android audio capture or energy claim."""
from pathlib import Path
import glob, os, subprocess, tempfile
root = Path(__file__).resolve().parents[1]
tools = Path(os.environ.get('MGS_KOTLIN_TOOLS', root / '.cache/kotlin-tools'))
java = tools / 'jdk4py/java-runtime/bin/java'
kernel = glob.glob(str(tools / 'run_kotlin_kernel/jars/*all.jar'))[0]
stdlib = glob.glob(str(tools / 'run_kotlin_kernel/jars/kotlin-stdlib*.jar'))[0]
base = root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture'
files = [base / name for name in ('MicrophoneAudioDsp.kt', 'VoiceNoiseReducer.kt', 'AudioStudioEngine.kt')]
bench = r'''package com.jubersaleem.mobilegamingstreamer.capture
import java.lang.management.ManagementFactory
import kotlin.math.abs
import kotlin.math.roundToInt
private val blackhole = java.util.concurrent.atomic.AtomicLong()
private fun old(m: ByteArray, g: ByteArray, mg: Float, gg: Float): ByteArray {
    val out = ByteArray(maxOf(m.size, g.size))
    var i = 0
    while (i < out.size) {
        fun read(x: ByteArray): Float = ((x[i].toInt() and 255) or (x[i+1].toInt() shl 8)).toShort().toFloat()
        val v = (if (i < m.size) read(m) * mg else 0f) + (if (i < g.size) read(g) * gg else 0f)
        val a = abs(v)
        val limited = if (a <= 28000f) v else (if (v < 0f) -1f else 1f) * (28000f + (a - 28000f) * .22f).coerceAtMost(32400f)
        val n = limited.roundToInt().coerceIn(-32768, 32767)
        out[i] = n.toByte(); out[i+1] = (n shr 8).toByte(); i += 2
    }
    return out
}
fun main() {
    val bean = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
    check(bean.isThreadAllocatedMemorySupported); bean.isThreadAllocatedMemoryEnabled = true
    val tid = Thread.currentThread().id
    val mic = ByteArray(1920) { (it * 17).toByte() }
    val game = ByteArray(1920) { (it * 31).toByte() }
    check(old(mic, game, 0f, 1.2f).contentEquals(Pcm16AudioMixer.mix(mic, game, 0f, 1.2f)))
    repeat(5000) { old(mic, game, 0f, 1.2f); Pcm16AudioMixer.mix(mic, game, 0f, 1.2f) }
    fun measure(label: String, fn: () -> ByteArray): Long {
        val alloc = bean.getThreadAllocatedBytes(tid); val start = System.nanoTime(); var sum = 0L
        repeat(25_000) { val output = fn(); sum += output[it % output.size].toLong() }
        val elapsed = System.nanoTime() - start; val bytes = bean.getThreadAllocatedBytes(tid) - alloc
        blackhole.set(sum); println("$label checksum=$sum nanos=$elapsed allocatedBytes=$bytes"); return sum
    }
    val a = measure("baseline") { old(mic, game, 0f, 1.2f) }
    val b = measure("optimized") { Pcm16AudioMixer.mix(mic, game, 0f, 1.2f) }
    check(a == b)
    println("25000 synthetic 10ms stereo blocks, muted microphone; fresh output buffers retained; no Android or energy measurements")
}
'''
with tempfile.TemporaryDirectory(prefix='mgs-mix-bench-') as temp:
    b = Path(temp) / 'MixBenchmark.kt'; b.write_text(bench)
    subprocess.run([str(java), '-Xmx1g', '-cp', kernel, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
        '-no-stdlib', '-no-reflect', '-cp', stdlib, '-d', temp] + list(map(str, files)) + [str(b)], check=True, cwd=root)
    subprocess.run([str(java), '-Xmx1g', '-cp', temp + ':' + stdlib,
        'com.jubersaleem.mobilegamingstreamer.capture.MixBenchmarkKt'], check=True, cwd=root)
