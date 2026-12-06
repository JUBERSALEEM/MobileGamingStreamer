#!/usr/bin/env python3
"""Compile the encoded projection fixture against API-36 signatures and stand-ins.

This is NOT an Android Gradle build or an executable instrumentation test.
The AndroidX test runner, scene, coordinator and presenter are stand-ins; only
CaptureConsumerFence, CaptureSizeMailbox, ResourceCompletion, CaptureOwnership,
and EncoderOutputEvidence are the real production sources. The JUnit wildcard
import alone is expanded for this harness's Kotlin JUnit stand-in. To reproduce,
install the harness JDK/Kotlin tools and provide ANDROID_API_JAR or run once with
`gh` authenticated and network access to GitHub. The cached third-party mirror
is pinned by SHA-256; it is not claimed to be the official Android SDK.
"""
from pathlib import Path
import glob
import hashlib
import os
import subprocess

root = Path(__file__).resolve().parents[2]
tools = Path(os.environ.get('MGS_KOTLIN_TOOLS', root / '.cache/kotlin-tools'))
java = tools / 'jdk4py/java-runtime/bin/java'
kernel = glob.glob(str(tools / 'run_kotlin_kernel/jars/*all.jar'))
stdlib = glob.glob(str(tools / 'run_kotlin_kernel/jars/kotlin-stdlib-*.jar'))
if not java.is_file() or not kernel or not stdlib:
    raise SystemExit('Missing local JVM/Kotlin compiler; no fixture compiled.')
jar = Path(os.environ.get('ANDROID_API_JAR', root / '.cache/android-api36/android.jar'))
if not jar.exists():
    jar.parent.mkdir(parents=True, exist_ok=True)
    result = subprocess.run(['gh', 'api', '-H', 'Accept: application/vnd.github.raw+json',
        'repos/Sable/android-platforms/contents/android-36/android.jar'], stdout=subprocess.PIPE, check=True)
    if hashlib.sha256(result.stdout).hexdigest() != 'd9eb9da824d9e247a352f570f01e1169e725b2954bca9e283a71786c59b59f9a':
        raise SystemExit('Mirrored API jar hash mismatch; no fixture compiled.')
    jar.write_bytes(result.stdout)
if not os.environ.get('ANDROID_API_JAR') and hashlib.sha256(jar.read_bytes()).hexdigest() != 'd9eb9da824d9e247a352f570f01e1169e725b2954bca9e283a71786c59b59f9a':
    raise SystemExit('Cached mirrored API jar hash mismatch; no fixture compiled.')
out = root / '.cache/encoded-fixture'
out.mkdir(parents=True, exist_ok=True)
fixture = root / 'app/src/androidTest/java/com/jubersaleem/mobilegamingstreamer/capture/EncodedProjectionFreshnessTest.kt'
imports = '\n'.join('import org.junit.Assert.' + name for name in
    ('assertEquals', 'assertTrue', 'assertFalse', 'assertNull', 'assertNotNull', 'fail'))
copy = out / fixture.name
copy.write_text(fixture.read_text().replace('import org.junit.Assert.*', imports))
base = root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture'
sources = [base / (name + '.kt') for name in ('CaptureConsumerFence', 'CaptureSizeMailbox',
    'CaptureOwnership', 'ResourceCompletion', 'EncoderOutputEvidence')]
sources += sorted((root / 'tools/jvm-harness/encoded-fixture-stubs').glob('*.kt'))
sources += [root / 'tools/jvm-harness/stubs/JunitStub.kt', copy]
subprocess.run([str(java), '-Xmx2g', '-cp', kernel[0], 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
    '-no-stdlib', '-no-reflect', '-cp', stdlib[0] + os.pathsep + str(jar), '-d', str(out / 'classes')]
    + list(map(str, sources)), check=True, cwd=root)
print('Encoded fixture compiled against API signatures and stand-ins; Android Gradle compilation and runtime remain unverified.')
