#!/usr/bin/env python3
"""Focused real pure-Kotlin contracts using the existing assertion/runner bridge.
Requires jdk4py + kotlin-jupyter-kernel in MGS_KOTLIN_TOOLS (default .cache/kotlin-tools).
Copies tests only to expand Assert wildcard imports unsupported by the Kotlin
assertion bridge. No test bodies/production sources are rewritten. This does NOT
compile Android/Compose/GL glue or run Robolectric/native graphics tests.
"""
from pathlib import Path
import subprocess,glob,shutil,os,sys
root=Path(__file__).resolve().parents[2]; os.chdir(root)
sys.path.insert(0, str(Path(__file__).resolve().parent))
from harness_sources import build
out=root/'tools/jvm-harness/out/pipeline';out.mkdir(parents=True,exist_ok=True)
tools=Path(os.environ.get('MGS_KOTLIN_TOOLS', str(root/'.cache/kotlin-tools'))); java=str(tools/'jdk4py/java-runtime/bin/java'); jars=tools/'run_kotlin_kernel/jars';kernel=glob.glob(str(jars/'*all.jar'))[0];std=glob.glob(str(jars/'kotlin-stdlib*.jar'))[0]
main,tests,imports=build(root)
copies=[]
for t in tests:
 p=out/t.name;p.write_text(t.read_text().replace('import org.junit.Assert.*',imports));copies.append(p)
classes=out/'classes';shutil.rmtree(classes,ignore_errors=True);classes.mkdir()
cmd=[java,'-Xmx2g','-cp',kernel,'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-cp',std,'-d',str(classes)]+[str(p) for p in main+copies+[root/'tools/jvm-harness/stubs/JunitStub.kt',root/'tools/jvm-harness/Runner.kt']]
r=subprocess.run(cmd);r.check_returncode()
subprocess.run([java,'-cp',str(classes)+':'+std,'RunnerKt',str(classes)],check=True)
