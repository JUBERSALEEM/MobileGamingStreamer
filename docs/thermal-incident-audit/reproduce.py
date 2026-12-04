#!/usr/bin/env python3
"""Compile the REAL production EncodedWorkloadGovernor + PolicyReproduction.kt and run the
T02/T03 reproductions. Uses the local JVM harness toolchain (jdk4py + kotlin-jupyter-kernel)
from MGS_KOTLIN_TOOLS (default .cache/kotlin-tools).

This is a contract-level reproduction against the actual shipped policy source — NOT a
thermal/device measurement. It does not measure heat, energy, or power.
"""
from pathlib import Path
import glob
import os
import subprocess
import tempfile

root = Path(__file__).resolve().parents[2]
os.chdir(root)
tools = Path(os.environ.get('MGS_KOTLIN_TOOLS', root / '.cache/kotlin-tools'))
java = tools / 'jdk4py/java-runtime/bin/java'
jars = tools / 'run_kotlin_kernel/jars'
kernel = glob.glob(str(jars / '*all.jar'))
std = glob.glob(str(jars / 'kotlin-stdlib-*.jar'))
if not java.is_file() or not kernel or not std:
    raise SystemExit('Missing local JVM/Kotlin compiler. Set MGS_KOTLIN_TOOLS or install '
                     'jdk4py + kotlin-jupyter-kernel. No checks executed.')

out = root / 'docs/thermal-incident-audit/out'
out.mkdir(parents=True, exist_ok=True)
classes = Path(tempfile.mkdtemp(prefix='policy-', dir=out))

capture = root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture'
main = [
    capture / 'EncodedWorkloadGovernor.kt',
    root / 'docs/thermal-incident-audit/PolicyReproduction.kt',
    root / 'tools/jvm-harness/stubs/JunitStub.kt',
    root / 'tools/jvm-harness/Runner.kt',
]

cmd = [str(java), '-Xmx1g', '-cp', kernel[0], 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
       '-no-stdlib', '-no-reflect', '-cp', std[0], '-d', str(classes)]
subprocess.run(cmd + [str(p) for p in main], check=True, cwd=root)
subprocess.run([str(java), '-cp', str(classes) + ':' + std[0],
                'com.jubersaleem.mobilegamingstreamer.capture.PolicyReproductionKt'],
               check=True, cwd=root)
