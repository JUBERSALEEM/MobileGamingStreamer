#!/usr/bin/env python3
"""Before/after JVM benchmark of the Phase 06 chat-refresh gating change.

Old shape (pre-Phase 06): every tick re-renders provider connection states
and the outbox; messages re-render only on snapshot identity change.
New shape (Phase 06): if the snapshot is unchanged, the whole tick returns
before any work; on change, messages use the incremental tail-append path.

This is a JVM control-logic microbenchmark: it deliberately measures the
chat/overlay bookkeeping, not Android views, rendering, or battery.
"""
from pathlib import Path
import glob, os, subprocess, tempfile

root = Path(__file__).resolve().parents[1]
tools = Path(os.environ.get('MGS_KOTLIN_TOOLS', root / '.cache/kotlin-tools'))
java = tools / 'jdk4py/java-runtime/bin/java'
kernel = glob.glob(str(tools / 'run_kotlin_kernel/jars/*all.jar'))[0]
stdlib = glob.glob(str(tools / 'run_kotlin_kernel/jars/kotlin-stdlib-*.jar'))[0]
if not java.is_file(): raise SystemExit('Kotlin/JVM tooling unavailable')
base = root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat'
files = [base / 'ChatModels.kt', base / 'ChatBus.kt']
files += [root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/overlay/OverlayChatRows.kt']
bench = r'''package com.jubersaleem.mobilegamingstreamer.bench
import com.jubersaleem.mobilegamingstreamer.chat.ChatBus
import com.jubersaleem.mobilegamingstreamer.chat.ChatMessage
import com.jubersaleem.mobilegamingstreamer.chat.ChatProviderId
import com.jubersaleem.mobilegamingstreamer.overlay.OverlayChatRows
import java.lang.management.ManagementFactory

const val MAX_ROWS = 30

fun main() {
    val bean = ManagementFactory.getThreadMXBean() as? com.sun.management.ThreadMXBean
    if (bean?.isThreadAllocatedMemorySupported == true) bean.isThreadAllocatedMemoryEnabled = true
    val thread = Thread.currentThread().id

    fun feed(tick: Int, prefix: String) {
        if (tick % 5 == 4) ChatBus.postMessage(ChatMessage("${prefix}$tick", ChatProviderId.YOUTUBE, "author", "hello", 0L))
    }
    fun snapshot(): ChatBus.Snapshot = ChatBus.current

    // ---- old shape: providers re-rendered every tick; messages on identity change
    ChatBus.reset()
    var lastMsgs: ChatBus.Snapshot? = null
    for (tick in 0 until 1_500) {
        feed(tick, "warm")
        val snap = snapshot()
        var acc = 0L
        snap.providers.forEach { (id, st) -> acc += "${id.name}:${st.state.name}".length.toLong() }
        if (snap !== lastMsgs) {
            lastMsgs = snap
            snap.messages.takeLast(MAX_ROWS).forEach { acc += "${it.provider.name}:${it.id}".length.toLong() }
        }
        if (acc == -1L) error("unreachable")
    }
    val oldStart = System.nanoTime()
    val oldAlloc0 = bean?.getThreadAllocatedBytes(thread) ?: 0
    var checksumA = 0L
    repeat(5_000) { tick ->
        feed(tick, "a")
        val snap = snapshot()
        snap.providers.forEach { (id, st) -> checksumA += "${id.name}:${st.state.name}".length.toLong() }
        if (snap !== lastMsgs) {
            lastMsgs = snap
            snap.messages.takeLast(MAX_ROWS).forEach { checksumA += "${it.provider.name}:${it.id}".length.toLong() }
        }
    }
    val oldElapsed = System.nanoTime() - oldStart
    val oldAlloc = bean?.getThreadAllocatedBytes(thread)?.let { it - oldAlloc0 }

    // ---- new shape: snapshot guard; tail-append on change
    ChatBus.reset()
    var last: ChatBus.Snapshot? = null
    var rendered = emptyList<String>()
    for (tick in 0 until 1_500) {
        feed(tick, "warm-b")
        val snap = snapshot()
        if (snap !== last) {
            val keys = snap.messages.takeLast(MAX_ROWS).map { "${it.provider.name}:${it.id}" }
            val shift = OverlayChatRows.shift(rendered, keys)
            rendered = keys // full window tracked; shift() decides how much to mount
            last = snap
        }
    }
    val newStart = System.nanoTime()
    val newAlloc0 = bean?.getThreadAllocatedBytes(thread) ?: 0
    var checksumB = 0L
    var appends = 0
    repeat(5_000) { tick ->
        feed(tick, "b")
        val snap = snapshot()
        if (snap === last) return@repeat
        val keys = snap.messages.takeLast(MAX_ROWS).map { "${it.provider.name}:${it.id}" }
        val shift = OverlayChatRows.shift(rendered, keys)
        if (shift != null) appends += 1 // interior match: only head rows are dropped
        rendered = keys
        checksumB += keys.size.toLong()
        last = snap
    }
    val newElapsed = System.nanoTime() - newStart
    val newAlloc = bean?.getThreadAllocatedBytes(thread)?.let { it - newAlloc0 }

    println("Steady-state: 5,000 ticks, one new message every 5 ticks (JVM control logic only; no views)")
    println("old shape (providers every tick, messages on change): wall_ms=${oldElapsed / 1_000_000} thread_alloc_bytes=${oldAlloc ?: "unavailable"} checksum=$checksumA")
    println("new shape (snapshot guard + tail-append):              wall_ms=${newElapsed / 1_000_000} thread_alloc_bytes=${newAlloc ?: "unavailable"} checksum=$checksumB append_path_hits=$appends")
    println("JVM control-logic microbenchmark only; not Android rendering/CPU/battery evidence.")
}
'''
with tempfile.TemporaryDirectory(prefix='mgs-overlay-refresh-bench-') as temp:
    benchFile = Path(temp) / 'OverlayChatRefreshBenchmark.kt'
    benchFile.write_text(bench)
    subprocess.run([str(java), '-Xmx1g', '-cp', kernel, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
        '-no-stdlib', '-no-reflect', '-cp', stdlib, '-d', temp] + list(map(str, files)) + [str(benchFile)], cwd=root, check=True)
    subprocess.run([str(java), '-Xmx1g', '-cp', temp + ':' + stdlib,
        'com.jubersaleem.mobilegamingstreamer.bench.OverlayChatRefreshBenchmarkKt'], cwd=root, check=True)
