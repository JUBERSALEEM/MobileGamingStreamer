#!/usr/bin/env python3
"""Compile and run the Phase 08 production-path benchmark (pure JVM).

Reuses the SAME main-source list as the JVM harness: the benchmark file lives in
the same package and is compiled in the same module, so it sees the internal
capture classes exactly as the tests do. Run the harness first.
"""
import os
import subprocess
import sys
from pathlib import Path

root = Path(__file__).resolve().parents[2]
os.chdir(root)
sys.path.insert(0, str(root / "tools/jvm-harness"))
from harness_sources import build

tools = Path(os.environ.get("MGS_KOTLIN_TOOLS", str(root / ".cache/kotlin-tools")))
java = str(tools / "jdk4py/java-runtime/bin/java")
jars = tools / "run_kotlin_kernel/jars"
import glob
kernel = glob.glob(str(jars / "*all.jar"))[0]
std = glob.glob(str(jars / "kotlin-stdlib*.jar"))[0]

main, tests, imports = build(root)
bench = root / "tools/phase08-benchmark/Benchmark.kt"
out = root / "tools/phase08-benchmark/out"
out.mkdir(parents=True, exist_ok=True)
import shutil
shutil.rmtree(out, ignore_errors=True)
out.mkdir(parents=True, exist_ok=True)
cmd = [
    java, "-Xmx2g", "-cp", kernel, "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler",
    "-no-stdlib", "-no-reflect", "-cp", std, "-d", str(out),
    *[str(p) for p in main], str(bench),
]
print("compiling benchmark module (main sources + benchmark file)")
subprocess.run(cmd, check=True)
print("running benchmark")
subprocess.run([java, "-Xmx1g", "-cp", f"{out}:{std}",
                "com.jubersaleem.mobilegamingstreamer.capture.BenchmarkKt"], check=True)
