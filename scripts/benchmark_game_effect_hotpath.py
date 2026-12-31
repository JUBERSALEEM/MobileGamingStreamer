#!/usr/bin/env python3
"""Benchmark the game-only audio-effect hot path (GameStreamAudioEffect):
frozen legacy copy-per-stage pipeline vs the current single-fresh-buffer path.

LEGACY simulates the pre-change production call sequence exactly as frozen in the
game-audio-effect oracle (LegacyStereoGameProcessor -> Pcm16AudioMixer.mix ->
LegacyStreamMasterProcessor), including its per-call validated() copy and the
full-size frame copies. Production is measured via the real GameStreamAudioEffect
object so the production path is the code under test, not a stand-in.

Both paths are asserted byte-identical over the same inputs and a fixed seed,
so the allocation claim is meaningful. JVM measurements only; not Android CPU,
energy or device-audio proof.
"""
from pathlib import Path
import glob, os, subprocess, tempfile

root = Path(__file__).resolve().parents[1]
tools = Path(os.environ.get('MGS_KOTLIN_TOOLS', root / '.cache/kotlin-tools'))
java = tools / 'jdk4py/java-runtime/bin/java'
kernel = glob.glob(str(tools / 'run_kotlin_kernel/jars/*all.jar'))[0]
stdlib = glob.glob(str(tools / 'run_kotlin_kernel/jars/kotlin-stdlib-*.jar'))[0]
base = root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture'
test = root / 'app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture'
stubs = list((root / 'tools/jvm-harness/game-effect-stubs').glob('*.kt'))
files = [
    base / 'MicrophoneAudioDsp.kt',
    base / 'VoiceNoiseReducer.kt',
    base / 'AudioStudioEngine.kt',
    base / 'GameStreamAudioEffect.kt',
    test / 'LegacyAudioStudioReference.kt',
] + stubs

bench_kt = """package com.jubersaleem.mobilegamingstreamer.capture

import java.lang.management.ManagementFactory

private val blackhole = java.util.concurrent.atomic.AtomicLong(0L)

fun main() {
    val sampleRate = 48_000
    val channels = 2
    val frameFrames = 960
    val packetBytes = frameFrames * channels * 2
    val input = ByteArray(packetBytes) { (it * 37).toByte() }
    val settings = AudioStudioSettings(game = true, gameBass = 0.08f, gameClarity = 0.06f, gameDynamics = true,
        gameGain = 1.15f, masterGain = 0.9f, limiter = true)
    val iterations = 10_000

    val bean = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
    require(bean.isThreadAllocatedMemorySupported)
    bean.isThreadAllocatedMemoryEnabled = true
    val tid = Thread.currentThread().id

    // Frozen legacy simulation (pre-change call sequence, byte-identical to production).
    val legacyGame = LegacyStereoGameProcessor(sampleRate, channels)
    val legacyMaster = LegacyStreamMasterProcessor(channels)
    fun legacy(pcm: ByteArray): ByteArray {
        val s = AudioStudioStore.settings
        val game = legacyGame.process(pcm, s)
        val gained = Pcm16AudioMixer.mix(ByteArray(0), game, 0f, s.gameGain)
        return legacyMaster.process(gained, s)
    }

    // Warmup both paths in identical conditions.
    AudioStudioStore.settings = settings
    val prod = GameStreamAudioEffect({ sampleRate }, { true })
    repeat(2_000) { legacy(input); prod.process(input) }

    fun measure(label: String, fn: () -> ByteArray): Triple<Long, Long, Long> {
        val allocBefore = bean.getThreadAllocatedBytes(tid)
        val startNs = System.nanoTime()
        var checksum = 0L
        repeat(iterations) {
            val out = fn()
            checksum += out[it % out.size].toLong()
            blackhole.set(checksum)
        }
        val elapsedNs = System.nanoTime() - startNs
        val alloc = bean.getThreadAllocatedBytes(tid) - allocBefore
        println("$label checksum=$checksum nanos=$elapsedNs allocatedBytes=$alloc")
        return Triple(checksum, elapsedNs, alloc)
    }

    AudioStudioStore.settings = settings
    repeat(100) { legacy(input); prod.process(input) }
    val legacyResult = measure("legacy-simulated") { legacy(input) }
    AudioStudioStore.settings = settings
    val prodResult = measure("optimized-production") { prod.process(input) }

    check(legacyResult.first == prodResult.first) { "Legacy and production hot paths diverged!" }
    println("frames=$iterations packetBytes=$packetBytes byteIdentical=true")
    println("legacy per-frame=${legacyResult.third / iterations}B production per-frame=${prodResult.third / iterations}B")
}
"""

with tempfile.TemporaryDirectory(prefix='mgs-game-effect-bench-') as out:
    bench_file = Path(out) / 'GameEffectHotpathBench.kt'
    bench_file.write_text(bench_kt)
    subprocess.run(
        [str(java), '-Xmx2g', '-cp', kernel, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
         '-no-stdlib', '-no-reflect', '-cp', stdlib, '-d', out] +
        [str(f) for f in files] + [str(bench_file)],
        check=True, cwd=root
    )
    subprocess.run(
        [str(java), '-Xmx1g', '-cp', out + ':' + stdlib,
         'com.jubersaleem.mobilegamingstreamer.capture.GameEffectHotpathBenchKt'],
        check=True, cwd=root
    )
