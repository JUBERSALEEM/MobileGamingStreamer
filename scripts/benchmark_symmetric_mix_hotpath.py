#!/usr/bin/env python3
"""Benchmark the symmetric-mix fast path (both legs equal length, gains != 0).

Frozen legacy oracle = the branch-heavy per-sample loop; production = the
current branchless symmetric fast path. Byte-identical output asserted.
JVM measurements only; not Android CPU/energy/device-audio proof.
"""
from pathlib import Path
import glob, os, subprocess, tempfile

root = Path(__file__).resolve().parents[1]
tools = Path(os.environ.get('MGS_KOTLIN_TOOLS', root / '.cache/kotlin-tools'))
java = tools / 'jdk4py/java-runtime/bin/java'
kernel = glob.glob(str(tools / 'run_kotlin_kernel/jars/*all.jar'))[0]
stdlib = glob.glob(str(tools / 'run_kotlin_kernel/jars/kotlin-stdlib-*.jar'))[0]
if not java.is_file() or not kernel or not stdlib:
    raise SystemExit('Kotlin/JVM tooling unavailable')
base = root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture'
files = [base / 'MicrophoneAudioDsp.kt', base / 'VoiceNoiseReducer.kt', base / 'AudioStudioEngine.kt']
bench = r'''package com.jubersaleem.mobilegamingstreamer.capture
import java.lang.management.ManagementFactory
import kotlin.math.abs
import kotlin.math.roundToInt
private fun legacy(mic: ByteArray, game: ByteArray, mg: Float, gg: Float): ByteArray {
    val ms = mic.size - mic.size % 2
    val gs = game.size - game.size % 2
    val out = ByteArray(maxOf(ms, gs))
    var i = 0
    while (i < out.size) {
        val m = if (i < ms) ((mic[i].toInt() and 255) or (mic[i + 1].toInt() shl 8)).toShort().toFloat() * mg else 0f
        val g = if (i < gs) ((game[i].toInt() and 255) or (game[i + 1].toInt() shl 8)).toShort().toFloat() * gg else 0f
        val sum = m + g
        val a = abs(sum)
        val limited = if (a <= 28000f) sum else (if (sum < 0f) -1f else 1f) * (28000f + (a - 28000f) * .22f).coerceAtMost(32400f)
        val n = limited.roundToInt().coerceIn(-32768, 32767)
        out[i] = n.toByte(); out[i + 1] = (n shr 8).toByte(); i += 2
    }
    return out
}
fun main() {
    val bean = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
    bean.isThreadAllocatedMemoryEnabled = true
    val tid = Thread.currentThread().id
    val frameBytes = 1920
    val mic = ByteArray(frameBytes) { (it * 7).toByte() }
    val game = ByteArray(frameBytes) { (it * 13).toByte() }
    require(legacy(mic, game, 1.2f, 1.1f).contentEquals(Pcm16AudioMixer.mix(mic, game, 1.2f, 1.1f))) { "symmetric fast path diverged" }
    repeat(5_000) { legacy(mic, game, 1.2f, 1.1f); Pcm16AudioMixer.mix(mic, game, 1.2f, 1.1f) }
    fun measure(label: String, fn: () -> ByteArray): Long {
        val alloc0 = bean.getThreadAllocatedBytes(tid)
        val start = System.nanoTime(); var sum = 0L
        repeat(50_000) { val o = fn(); sum += o[it % o.size].toLong() }
        val elapsed = System.nanoTime() - start
        val bytes = bean.getThreadAllocatedBytes(tid) - alloc0
        println("$label nanos=$elapsed allocatedBytes=$bytes checksum=$sum")
        return sum
    }
    val a = measure("legacy-branchy") { legacy(mic, game, 1.2f, 1.1f) }
    val b = measure("branchless-production") { Pcm16AudioMixer.mix(mic, game, 1.2f, 1.1f) }
    check(a == b)
    println("50000 synthetic symmetric 10ms stereo mixes; fresh output buffers retained; JVM benchmark only")
}
'''
with tempfile.TemporaryDirectory(prefix='mgs-sym-mix-bench-') as temp:
    benchFile = Path(temp) / 'SymmetricMixBenchmark.kt'
    benchFile.write_text(bench)
    subprocess.run([str(java), '-Xmx1g', '-cp', kernel, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
        '-no-stdlib', '-no-reflect', '-cp', stdlib, '-d', temp] + list(map(str, files)) + [str(benchFile)], cwd=root, check=True)
    subprocess.run([str(java), '-Xmx1g', '-cp', temp + ':' + stdlib,
        'com.jubersaleem.mobilegamingstreamer.capture.SymmetricMixBenchmarkKt'], cwd=root, check=True)
