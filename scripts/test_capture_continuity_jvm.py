#!/usr/bin/env python3
"""Run production pure lifecycle policies and continuity source assertions.
Not Android MediaProjection, EGL, AudioRecord or network execution.
"""
from pathlib import Path
import os
import shutil
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
tools = Path(os.environ.get('MGS_KOTLIN_TOOLS', str(root / '.cache/kotlin-tools')))
compiler = Path(os.environ.get(
    'MGS_KOTLIN_COMPILER',
    str(root / '.cache/kotlin-npm/compiler-2.2.20/bin/kotlinc'),
))
java_home = Path(os.environ.get('JAVA_HOME', str(tools / 'jdk4py/java-runtime')))
java = java_home / 'bin/java'
if not java.is_file():
    from_path = shutil.which('java')
    if from_path:
        java = Path(from_path).resolve()
        java_home = java.parent.parent
if not compiler.is_file() or not java.is_file():
    raise SystemExit('Need Kotlin compiler 2.2.20 and a JDK; set MGS_KOTLIN_COMPILER, JAVA_HOME, or MGS_KOTLIN_TOOLS. No checks executed.')
lib = compiler.parent.parent / 'lib'
stdlib = lib / 'kotlin-stdlib.jar'
stdlib_jdk8 = lib / 'kotlin-stdlib-jdk8.jar'
if not stdlib.is_file() or not stdlib_jdk8.is_file():
    raise SystemExit(f'Missing Kotlin standard library jars alongside {compiler}. No checks executed.')
classpath = str(stdlib) + ':' + str(stdlib_jdk8)
runtime_env = os.environ.copy()
runtime_env['JAVA_HOME'] = str(java_home)
runtime_env['PATH'] = str(java_home / 'bin') + os.pathsep + runtime_env.get('PATH', '')
out = root / 'tools/jvm-harness/out/continuity'
out.mkdir(parents=True, exist_ok=True)
classes = Path(tempfile.mkdtemp(prefix='classes-', dir=out))
base = root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture'
test = root / 'app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture'
sources = [base / (n + '.kt') for n in ('StreamConnectionPolicy', 'StreamRecoveryDriver',
           'StreamSessionGate', 'StreamCallbackRouter', 'CaptureSessionPolicy')]
sources += [test / (n + '.kt') for n in ('StreamContinuityTest', 'StreamReauthIsolationTest')]
sources += [root / 'tools/jvm-harness/stubs/JunitStub.kt', root / 'tools/jvm-harness/Runner.kt']
subprocess.run([str(compiler), '-J-Xmx2g', '-no-stdlib', '-no-reflect', '-cp', classpath,
                '-d', str(classes)] + list(map(str, sources)), check=True, cwd=root, env=runtime_env)
subprocess.run([str(java), '-cp', str(classes) + ':' + classpath, 'RunnerKt', str(classes)], check=True, cwd=root, env=runtime_env)
