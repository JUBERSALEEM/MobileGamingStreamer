#!/usr/bin/env python3
"""Benchmark VoiceOptimizer + Pcm16AudioMixer + StreamMasterProcessor in-place vs multi-copy hot path."""
from pathlib import Path
import glob, os, subprocess, tempfile

root = Path(__file__).resolve().parents[1]
tools = Path(os.environ.get('MGS_KOTLIN_TOOLS', root / '.cache/kotlin-tools'))
java = tools / 'jdk4py/java-runtime/bin/java'
kernel = glob.glob(str(tools / 'run_kotlin_kernel/jars/*all.jar'))
stdlib = glob.glob(str(tools / 'run_kotlin_kernel/jars/kotlin-stdlib-*.jar'))
if not java.exists() or not kernel or not stdlib:
    raise SystemExit('Kotlin/JVM tooling unavailable')

base = root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture'
files = [
    base / 'MicrophoneAudioDsp.kt',
    base / 'VoiceNoiseReducer.kt',
    base / 'AudioStudioEngine.kt',
]

bench_kt = """package com.jubersaleem.mobilegamingstreamer.capture

import kotlin.math.PI
import kotlin.math.sin

fun main() {
    val sampleRate = 48_000
    val channels = 2
    val framesPerPacket = 960 // 20 ms at 48 kHz
    val packetBytes = framesPerPacket * channels * 2
    val input = ByteArray(packetBytes)
    for (f in 0 until framesPerPacket) {
        val l = (sin(2.0 * PI * 800.0 * f / sampleRate) * 6000).toInt()
        val r = (sin(2.0 * PI * 800.0 * f / sampleRate) * 3000).toInt()
        input[f * 4] = l.toByte()
        input[f * 4 + 1] = (l shr 8).toByte()
        input[f * 4 + 2] = r.toByte()
        input[f * 4 + 3] = (r shr 8).toByte()
    }
    val settings = AudioStudioSettings()
    val iterations = 10_000

    // Warmup
    val warmOpt = VoiceOptimizer(sampleRate, channels)
    val warmMaster = StreamMasterProcessor(channels)
    repeat(1_000) {
        val out = warmOpt.process(input, 0, input.size, settings, false)
        Pcm16AudioMixer.scaleInPlace(out, 1.2f)
        warmMaster.processOwned(out, settings)
    }

    // Legacy multi-copy chain simulation (7 ByteArray allocations per packet + mixer copy + master copy = 9 allocations/packet)
    val hp = MicrophoneHighPass(sampleRate, channels, 80f)
    val rp = MicrophoneHighPass(sampleRate, channels, 80f)
    val nr = VoiceNoiseReducer(sampleRate, channels, false)
    val gate = VoiceNoiseGate(sampleRate, channels)
    val agc = VoiceAutoGain(sampleRate, channels, maxGainDb = 6f)
    val comp = VoiceCompressor(sampleRate, channels)
    val eq = VoicePresenceEq(sampleRate, channels, gainDb = 1f)
    val legacyMaster = StreamMasterProcessor(channels)
    System.gc()
    val legacyStartNs = System.nanoTime()
    var legacyLast = ByteArray(0)
    repeat(iterations) {
        var s = hp.process(input, 0, input.size)
        s = rp.process(s)
        s = nr.process(s)
        s = gate.process(s)
        s = agc.process(s, allowBoost = nr.speechLikely)
        s = comp.process(s)
        s = eq.process(s)
        s = Pcm16AudioMixer.mix(s, null, 1.2f, 0f)
        legacyLast = legacyMaster.process(s, settings)
    }
    val legacyElapsedMs = (System.nanoTime() - legacyStartNs) / 1_000_000.0

    // Optimized in-place chain (1 ByteArray allocation per packet)
    val opt = VoiceOptimizer(sampleRate, channels)
    val optMaster = StreamMasterProcessor(channels)
    System.gc()
    val optStartNs = System.nanoTime()
    var optLast = ByteArray(0)
    repeat(iterations) {
        val s = opt.process(input, 0, input.size, settings, false)
        Pcm16AudioMixer.scaleInPlace(s, 1.2f)
        optLast = optMaster.processOwned(s, settings)
    }
    val optElapsedMs = (System.nanoTime() - optStartNs) / 1_000_000.0

    check(legacyLast.contentEquals(optLast)) { "In-place output differed from legacy multi-copy output!" }
    val legacyAllocsBytes = iterations.toLong() * packetBytes * 9L
    val optAllocsBytes = iterations.toLong() * packetBytes * 1L
    println("AUDIO_HOTPATH_BENCHMARK frames=$iterations packetBytes=$packetBytes bitIdentical=true " +
        "legacyMs=${"%.2f".format(java.util.Locale.US, legacyElapsedMs)} " +
        "optimizedMs=${"%.2f".format(java.util.Locale.US, optElapsedMs)} " +
        "legacyHeapBytes=$legacyAllocsBytes optimizedHeapBytes=$optAllocsBytes " +
        "heapReductionPct=${"%.1f".format(java.util.Locale.US, (1.0 - optAllocsBytes.toDouble() / legacyAllocsBytes) * 100.0)}")
}
"""

with tempfile.TemporaryDirectory(prefix='mgs-audio-bench-') as out:
    bench_file = Path(out) / 'AudioHotpathBenchmark.kt'
    bench_file.write_text(bench_kt)
    subprocess.run(
        [str(java), '-Xmx2g', '-cp', kernel[0], 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
         '-no-stdlib', '-no-reflect', '-cp', stdlib[0], '-d', out] +
        [str(f) for f in files] + [str(bench_file)],
        check=True, cwd=root
    )
    subprocess.run(
        [str(java), '-Xmx1g', '-cp', out + ':' + stdlib[0],
         'com.jubersaleem.mobilegamingstreamer.capture.AudioHotpathBenchmarkKt'],
        check=True, cwd=root
    )
