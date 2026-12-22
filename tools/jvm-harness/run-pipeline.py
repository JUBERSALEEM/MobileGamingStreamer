#!/usr/bin/env python3
"""Compile and run the focused pure-Kotlin capture contract suite.

Uses the project's Kotlin 2.2.20 compiler by default (override with
MGS_KOTLIN_COMPILER) and the minimal JUnit bridge already used by this harness.
Tests are copied only to expand wildcard Assert imports unsupported by the
bridge; production sources and test bodies are compiled unchanged. This does
not compile Android/Compose/GL glue or run Robolectric/native graphics tests.
"""
from pathlib import Path
import os
import shutil
import subprocess
import sys

root = Path(__file__).resolve().parents[2]
os.chdir(root)
sys.path.insert(0, str(Path(__file__).resolve().parent))
from harness_sources import build

out = root / "tools/jvm-harness/out/pipeline"
out.mkdir(parents=True, exist_ok=True)
tools = Path(os.environ.get("MGS_KOTLIN_TOOLS", str(root / ".cache/kotlin-tools")))
compiler = Path(os.environ.get(
    "MGS_KOTLIN_COMPILER",
    str(root / ".cache/kotlin-npm/compiler-2.2.20/bin/kotlinc"),
))
java_home = Path(os.environ.get("JAVA_HOME", str(tools / "jdk4py/java-runtime")))
java = java_home / "bin/java"
if not java.is_file():
    from_path = shutil.which("java")
    if not from_path:
        raise SystemExit("Missing Java runtime; set JAVA_HOME or install JDK 17")
    java = Path(from_path).resolve()
    java_home = java.parent.parent
if not compiler.is_file():
    raise SystemExit(
        "Missing Kotlin 2.2.20 compiler. Set MGS_KOTLIN_COMPILER to the pinned "
        "kotlinc executable; no capture checks executed."
    )

lib = compiler.parent.parent / "lib"
stdlib = lib / "kotlin-stdlib.jar"
stdlib_jdk8 = lib / "kotlin-stdlib-jdk8.jar"
if not stdlib.is_file() or not stdlib_jdk8.is_file():
    raise SystemExit(f"Kotlin stdlib jars are missing alongside {compiler}")
classpath = str(stdlib) + ":" + str(stdlib_jdk8)
runtime_env = os.environ.copy()
runtime_env["JAVA_HOME"] = str(java_home)
runtime_env["PATH"] = str(java_home / "bin") + os.pathsep + runtime_env.get("PATH", "")

main, tests, imports = build(root)
copies = []
for source in tests:
    destination = out / source.name
    destination.write_text(source.read_text().replace("import org.junit.Assert.*", imports))
    copies.append(destination)

classes = out / "classes"
shutil.rmtree(classes, ignore_errors=True)
classes.mkdir()
cmd = [
    str(compiler), "-J-Xmx2g", "-no-stdlib", "-no-reflect",
    "-cp", classpath, "-d", str(classes),
]
cmd += [str(path) for path in main + copies + [
    root / "tools/jvm-harness/stubs/JunitStub.kt",
    root / "tools/jvm-harness/Runner.kt",
]]
print(f"Compiling capture contract sources with {compiler}", flush=True)
subprocess.run(cmd, check=True, env=runtime_env)
print("Running capture contract suite", flush=True)
subprocess.run([
    str(java), "-cp", str(classes) + ":" + classpath,
    "RunnerKt", str(classes),
], check=True, env=runtime_env)
