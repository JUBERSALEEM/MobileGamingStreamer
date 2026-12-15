#!/usr/bin/env python3
"""Compile the production presenter against deterministic JVM GL stubs; not Android execution."""
from pathlib import Path
import glob, os, subprocess, tempfile
root = Path(__file__).resolve().parents[2]
tools = Path(os.environ.get('MGS_KOTLIN_TOOLS', root / '.cache/kotlin-tools'))
java = tools / 'jdk4py/java-runtime/bin/java'
kernel = glob.glob(str(tools / 'run_kotlin_kernel/jars/*all.jar'))[0]
stdlib = glob.glob(str(tools / 'run_kotlin_kernel/jars/kotlin-stdlib*.jar'))[0]
base = root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture'
sources = [base / (name + '.kt') for name in ['IsolatedEncoderSurface', 'OutputFrameMailbox', 'GpuCompletionWait', 'RetireablePresenter']]
sources += [root / 'scene-engine/src/main/java/com/jubersaleem/mobilegamingstreamer/sceneengine/VideoPipelineProbe.kt']
sources += sorted((root / 'tools/jvm-harness/gpu-sync').glob('*.kt'))
with tempfile.TemporaryDirectory(prefix='mgs-gpu-sync-') as temp:
    subprocess.run([str(java), '-Xmx1g', '-cp', kernel, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
                    '-nowarn', '-no-stdlib', '-no-reflect', '-cp', stdlib, '-d', temp] + list(map(str, sources)), check=True)
    subprocess.run([str(java), '-cp', temp + ':' + stdlib,
                    'com.jubersaleem.mobilegamingstreamer.capture.SyncHarnessKt'], check=True)
