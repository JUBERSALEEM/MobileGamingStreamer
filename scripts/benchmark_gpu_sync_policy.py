#!/usr/bin/env python3
"""Synthetic JVM wait-policy benchmark. No EGL calls or Android GPU timing."""
from pathlib import Path
import glob, os, subprocess, tempfile
root = Path(__file__).resolve().parents[1]
tools = Path(os.environ.get('MGS_KOTLIN_TOOLS', root / '.cache/kotlin-tools'))
java = tools / 'jdk4py/java-runtime/bin/java'
kernel = glob.glob(str(tools / 'run_kotlin_kernel/jars/*all.jar'))[0]
stdlib = glob.glob(str(tools / 'run_kotlin_kernel/jars/kotlin-stdlib*.jar'))[0]
source = root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/GpuCompletionWait.kt'
benchmark = r'''package com.jubersaleem.mobilegamingstreamer.capture
fun main() {
    val count = 200_000
    fun run(old: Boolean): Long {
        var calls = 0L
        repeat(count) {
            var time = 0L
            val wait: (Long) -> GpuCompletionWait.Result = { delay ->
                calls++; time += delay; GpuCompletionWait.Result.TIMEOUT
            }
            if (old) {
                val start = time
                while (true) {
                    val remaining = 2_000_000_000L - (time - start)
                    if (remaining <= 0) break
                    wait(minOf(remaining, 50_000_000L))
                }
            } else check(!GpuCompletionWait.await(wait, { time }))
        }
        return calls
    }
    repeat(3) { run(true); run(false) }
    for (old in listOf(true, false)) {
        val start = System.nanoTime(); val calls = run(old); val elapsed = System.nanoTime() - start
        println("${if (old) "before" else "after"} waits=$count fakeDriverCalls=$calls nanos=$elapsed")
    }
    println("Simulated timeout policy only; no EGL, GPU, Android, power or frame timing")
}
'''
with tempfile.TemporaryDirectory(prefix='mgs-sync-bench-') as temp:
    b = Path(temp) / 'SyncBenchmark.kt'; b.write_text(benchmark)
    subprocess.run([str(java), '-Xmx1g', '-cp', kernel, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
                    '-no-stdlib', '-no-reflect', '-cp', stdlib, '-d', temp, str(source), str(b)], check=True)
    subprocess.run([str(java), '-Xmx1g', '-cp', temp + ':' + stdlib,
                    'com.jubersaleem.mobilegamingstreamer.capture.SyncBenchmarkKt'], check=True)
