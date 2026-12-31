#!/usr/bin/env python3
"""Compile and run focused real chat/direct pure-Kotlin contracts.

Uses the installed Kotlin compiler matching the project, expands only star
imports from the minimal JUnit assertion bridge, and compiles production files
plus tests without Android/Compose glue. No test bodies or production sources
are rewritten.
"""
from pathlib import Path
import os
import shutil
import subprocess

root = Path(__file__).resolve().parents[2]
os.chdir(root)
tools = Path(os.environ.get("MGS_KOTLIN_TOOLS", str(root / ".cache/kotlin-tools")))
compiler = Path(os.environ.get("MGS_KOTLIN_COMPILER", str(root / ".cache/kotlin-npm/compiler-2.2.20/bin/kotlinc")))
java_home = Path(os.environ.get("JAVA_HOME", str(tools / "jdk4py/java-runtime")))
java = java_home / "bin/java"
if not java.is_file():
    from_path = shutil.which("java")
    if from_path:
        java = Path(from_path).resolve()
        java_home = java.parent.parent
if not compiler.is_file() or not java.is_file():
    raise SystemExit("Need Kotlin compiler 2.2.20 and a JDK; set MGS_KOTLIN_COMPILER, JAVA_HOME, or MGS_KOTLIN_TOOLS")

out = root / "tools/jvm-harness/out/chat-contracts"
tests_out = out / "tests"
classes = out / "classes"
shutil.rmtree(out, ignore_errors=True)
tests_out.mkdir(parents=True)
classes.mkdir(parents=True)

prod = [
    "app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/ChatBackoff.kt",
    "app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/ChatBus.kt",
    "app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/ChatDeviceAuth.kt",
    "app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/ChatMessageDeduplicator.kt",
    "app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/ChatModels.kt",
    "app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/ChatNetworkChangeSource.kt",
    "app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/ChatProvider.kt",
    "app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/ChatQuotaLedger.kt",
    "app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/ChatRateLimiter.kt",
    "app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/ChatRecoveryPolicy.kt",
    "app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/ChatSessionManager.kt",
    "app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/ChatSessionMode.kt",
    "app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/ChatSessionQuotaGuard.kt",
    "app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/HttpTransport.kt",
    "app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/JsonLite.kt",
    "app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeApiRequestLedger.kt",
    "app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeChatApi.kt",
    "app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeChatProvider.kt",
    "app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeChatStream.kt",
    "app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeChatTransportCoordinator.kt",
    "app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeTokenSupplier.kt",
    "app/src/main/java/com/jubersaleem/mobilegamingstreamer/direct/CdnProfile.kt",
    "app/src/main/java/com/jubersaleem/mobilegamingstreamer/direct/DirectErrors.kt",
    "app/src/main/java/com/jubersaleem/mobilegamingstreamer/direct/DirectQuota.kt",
    "app/src/main/java/com/jubersaleem/mobilegamingstreamer/direct/DirectStats.kt",
    "app/src/main/java/com/jubersaleem/mobilegamingstreamer/direct/QuotaAccounting.kt",
    "app/src/main/java/com/jubersaleem/mobilegamingstreamer/direct/YouTubeDirectApi.kt",
    "app/src/main/java/com/jubersaleem/mobilegamingstreamer/direct/YouTubeSessionTelemetry.kt",
    "app/src/main/java/com/jubersaleem/mobilegamingstreamer/StreamUrlValidator.kt",
    "app/src/main/java/com/jubersaleem/mobilegamingstreamer/diagnostics/RuntimeBreadcrumbs.kt",
    "rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/RtmpEndpointPolicy.kt",
]
prod += [name.strip() for name in os.environ.get("MGS_CHAT_EXTRA_PROD", "").split(",") if name.strip()]

tests = [
    "app/src/test/java/com/jubersaleem/mobilegamingstreamer/chat/ChatQuotaLedgerTest.kt",
    "app/src/test/java/com/jubersaleem/mobilegamingstreamer/chat/ChatRecoveryPolicyTest.kt",
    "app/src/test/java/com/jubersaleem/mobilegamingstreamer/chat/ChatSessionQuotaGuardTest.kt",
    "app/src/test/java/com/jubersaleem/mobilegamingstreamer/chat/ChatTransportIsolationTest.kt",
    "app/src/test/java/com/jubersaleem/mobilegamingstreamer/chat/UrlConnectionTransportContractTest.kt",
    "app/src/test/java/com/jubersaleem/mobilegamingstreamer/chat/ChatMessageDeduplicatorTest.kt",
    "app/src/test/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeApiRequestLedgerTest.kt",
    "app/src/test/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeChatTransportCoordinatorTest.kt",
    "app/src/test/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeChatFallbackIntegrationTest.kt",
    "app/src/test/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeChatNetworkChangeTest.kt",
    "app/src/test/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeChatLifecycleFenceTest.kt",
    "app/src/test/java/com/jubersaleem/mobilegamingstreamer/chat/SixHourApiUsageSimulationTest.kt",
    "app/src/test/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeContinuousChatTest.kt",
    "app/src/test/java/com/jubersaleem/mobilegamingstreamer/direct/DirectQuotaReserveTest.kt",
    "app/src/test/java/com/jubersaleem/mobilegamingstreamer/direct/DirectStatsTest.kt",
    "app/src/test/java/com/jubersaleem/mobilegamingstreamer/direct/DirectStatsBackoffTest.kt",
    "app/src/test/java/com/jubersaleem/mobilegamingstreamer/direct/YouTubeSessionTelemetryTest.kt",
]
tests += [name.strip() for name in os.environ.get("MGS_CHAT_EXTRA_TESTS", "").split(",") if name.strip()]
selected = {name.strip() for name in os.environ.get("MGS_CHAT_TESTS", "").split(",") if name.strip()}
if selected:
    tests = [rel for rel in tests if Path(rel).name in selected]
    if not tests:
        raise SystemExit(f"MGS_CHAT_TESTS matched no known test file: {sorted(selected)}")

assertions = (
    "assertArrayEquals", "assertEquals", "assertFalse", "assertNotEquals",
    "assertNotNull", "assertNotSame", "assertNull", "assertSame", "assertTrue", "fail",
)
imports = "\n".join(f"import org.junit.Assert.{name}" for name in assertions)
for rel in tests:
    source = root / rel
    if not source.is_file():
        raise SystemExit(f"Missing test source: {rel}")
    destination = tests_out / source.name
    destination.write_text(source.read_text().replace("import org.junit.Assert.*", imports))

lib = compiler.parent.parent / "lib"
classpath = ":".join(str(lib / name) for name in ("kotlin-stdlib.jar", "kotlin-stdlib-jdk8.jar"))
runtime_env = os.environ.copy()
runtime_env["JAVA_HOME"] = str(java_home)
runtime_env["PATH"] = str(java_home / "bin") + os.pathsep + runtime_env.get("PATH", "")
cmd = [str(compiler), "-no-stdlib", "-no-reflect", "-cp", classpath, "-d", str(classes)]
cmd += [str(root / rel) for rel in prod]
cmd += [str(path) for path in sorted(tests_out.glob("*.kt"))]
cmd += [str(root / "tools/jvm-harness/stubs/JunitStub.kt"), str(root / "tools/jvm-harness/Runner.kt")]
print("Compiling focused chat/direct production sources and tests with Kotlin 2.2.20", flush=True)
subprocess.run(cmd, check=True, env=runtime_env)
print("Running focused chat/direct contract suite", flush=True)
subprocess.run(
    [str(java), "-cp", str(classes) + ":" + classpath, "RunnerKt", str(classes)],
    check=True,
    env=runtime_env,
)
