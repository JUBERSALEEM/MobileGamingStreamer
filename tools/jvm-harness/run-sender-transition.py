#!/usr/bin/env python3
"""Compile actual RtmpSender with deterministic fake queue, packetizers and socket.
Not an Android, RootEncoder BaseSender, real socket or receiver test."""
from pathlib import Path
import glob, os, subprocess, shutil
root = Path(__file__).resolve().parents[2]; os.chdir(root)
tools = Path(os.environ.get('MGS_KOTLIN_TOOLS', root/'.cache/kotlin-tools'))
java = tools/'jdk4py/java-runtime/bin/java'; jars = tools/'run_kotlin_kernel/jars'
kernel = glob.glob(str(jars/'*all.jar'))[0]; std = glob.glob(str(jars/'kotlin-stdlib*.jar'))[0]
out=root/'tools/jvm-harness/out/sender-transition'; shutil.rmtree(out,ignore_errors=True);out.mkdir(parents=True)
rtmp=root/'rtmp-transport/src/main/java/com/pedro/rtmp'
sources=list((root/'tools/jvm-harness/sender-stubs').glob('*.kt'))
sources += [root/'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/VideoPublicationBatch.kt',rtmp/'rtmp/RtmpSender.kt',rtmp/'rtmp/SenderVideoOwnership.kt',rtmp/'rtmp/DeliveryStats.kt',rtmp/'flv/BasePacket.kt',rtmp/'flv/FlvPacket.kt',rtmp/'flv/FlvType.kt',root/'tools/jvm-harness/sender-tests/RtmpSenderTransitionTest.kt',root/'tools/jvm-harness/stubs/JunitStub.kt',root/'tools/jvm-harness/Runner.kt']
cp=std+':'+kernel
subprocess.run([str(java),'-Xmx2g','-cp',kernel,'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-cp',cp,'-d',str(out)]+list(map(str,sources)),check=True)
subprocess.run([str(java),'-cp',str(out)+':'+cp,'RunnerKt',str(out)],check=True)
