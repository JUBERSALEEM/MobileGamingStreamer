#!/usr/bin/env python3
"""Measure JVM snapshot-selection overhead only; not Android/GPU performance."""
from pathlib import Path
import glob, os, subprocess, tempfile

root = Path(__file__).resolve().parents[1]
tools = Path(os.environ.get('MGS_KOTLIN_TOOLS', root / '.cache/kotlin-tools'))
java = tools / 'jdk4py/java-runtime/bin/java'
kernel = glob.glob(str(tools / 'run_kotlin_kernel/jars/*all.jar'))[0]
stdlib = glob.glob(str(tools / 'run_kotlin_kernel/jars/kotlin-stdlib*.jar'))[0]
source = root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/RenderSnapshotCache.kt'
benchmark = r'''package com.jubersaleem.mobilegamingstreamer.capture
import java.lang.management.ManagementFactory

private data class State(val active: Set<String>)
private val blackhole = java.util.concurrent.atomic.AtomicLong()
fun main() {
    val bean = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
    check(bean.isThreadAllocatedMemorySupported)
    bean.isThreadAllocatedMemoryEnabled = true
    val thread = Thread.currentThread().id
    val state = State(setOf("a", "b"))
    val pipelines = listOf("a", "b", "c")
    val cache = RenderSnapshotCache<State, String>()
    val due = ArrayList<String>()
    fun old(frames: Int): Long {
        var sum = 0L
        repeat(frames) { frame ->
            val active = pipelines.filter { it in state.active }
            val selected = active.filter { frame % 2 == 0 || it == "a" }
            for (item in selected) sum += item.length
        }
        return sum
    }
    fun improved(frames: Int): Long {
        var sum = 0L
        repeat(frames) { frame ->
            val active = cache.get(state, 1) { pipelines.filter { it in state.active } }
            due.clear()
            var i = 0
            while (i < active.size) {
                val item = active[i++]
                if (frame % 2 == 0 || item == "a") due.add(item)
            }
            i = 0
            while (i < due.size) sum += due[i++].length
        }
        return sum
    }
    repeat(5) { check(old(20_000) == improved(20_000)) }
    fun measure(label: String, run: () -> Long): Pair<Long, Long> {
        val alloc = bean.getThreadAllocatedBytes(thread)
        val start = System.nanoTime()
        val sum = run()
        val ns = System.nanoTime() - start
        val bytes = bean.getThreadAllocatedBytes(thread) - alloc
        blackhole.set(sum)
        println("$label checksum=$sum nanos=$ns allocatedBytes=$bytes")
        return sum to bytes
    }
    val before = measure("baseline") { old(300_000) }
    val after = measure("cached") { improved(300_000) }
    check(before.first == after.first)
    println("render snapshot selection only; 300000 synthetic frames; no GPU or Android measurements")
}
'''
with tempfile.TemporaryDirectory(prefix='mgs-render-bench-') as temp:
    b = Path(temp) / 'RenderBenchmark.kt'; b.write_text(benchmark)
    subprocess.run([str(java), '-Xmx1g', '-cp', kernel,
        'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
        '-cp', stdlib, '-d', temp, str(source), str(b)], check=True, cwd=root)
    subprocess.run([str(java), '-Xmx1g', '-cp', temp + ':' + stdlib,
        'com.jubersaleem.mobilegamingstreamer.capture.RenderBenchmarkKt'], check=True, cwd=root)
