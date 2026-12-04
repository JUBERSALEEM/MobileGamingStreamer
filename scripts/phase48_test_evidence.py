"""Publish exact JUnit counts/failure stacks without hiding failed tasks."""
import json
from pathlib import Path
import xml.etree.ElementTree as ET
import sys
from collections import defaultdict
root=Path(sys.argv[1]); out=Path(sys.argv[2]); out.parent.mkdir(parents=True,exist_ok=True)
rows=[]
for p in root.rglob('TEST-*.xml'):
    tree=ET.parse(p).getroot()
    failures=[]
    for t in tree.iter('testcase'):
        for f in list(t):
            if f.tag in ('failure','error'):
                message=f"{t.get('classname')}.{t.get('name')}: {f.get('message')}\n{f.text or ''}"
                failures.append(message)
                chunks=[message[i:i+2800] for i in range(0,len(message),2800)]
                for index,chunk in enumerate(chunks):
                    escaped=chunk.replace('%','%25').replace('\r','%0D').replace('\n','%0A')
                    print(f'::warning title=Exact JUnit failure part {index+1}/{len(chunks)}::{escaped}')
    rows.append(dict(path=str(p),tests=int(tree.get('tests',0)),failures=int(tree.get('failures',0)),errors=int(tree.get('errors',0)),skipped=int(tree.get('skipped',0)),stacks=failures))
out.write_text(json.dumps(rows,indent=2))
counts=defaultdict(lambda:dict(tests=0,failures=0,errors=0,skipped=0))
for row in rows:
    module=next((p for p in Path(row['path']).parts if p in ('app','scene-engine','rtmp-transport')), 'unknown')
    for key in counts[module]: counts[module][key]+=row[key]
print('::notice title=JUnit counts::'+json.dumps(counts))
