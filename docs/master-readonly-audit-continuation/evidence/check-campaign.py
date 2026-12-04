"""Audit evidence only: verify protected hashes, refresh queue and category counts. Never grants review credit."""
import csv,json,hashlib,collections,subprocess,sys
from pathlib import Path
r=Path(__file__).resolve().parents[1];e=r/'evidence';label=sys.argv[1]
old=json.loads((e/'checkpoint-preservation.json').read_text());bad=[]
for x in json.loads((e/'preservation-before.json').read_text()):
 p=Path(x['path']);data=p.read_bytes() if p.exists() else b''
 if str(p)==old['allowed_append_only_master']:data=data[:old['original_master_prefix_bytes']]; expected=old['original_master_prefix_sha256']
 else:expected=x['sha256']
 if not p.exists() or hashlib.sha256(data).hexdigest()!=expected:bad.append(str(p))
rows=list(csv.DictReader((r/'PATH-COVERAGE.csv').open()));by={x['path']:x for x in rows}
queue=list(csv.DictReader((r/'EXECUTION-QUEUE.csv').open()))
for x in queue:x['queue_state']=by[x['path']]['semantic_status']
with (r/'EXECUTION-QUEUE.csv').open('w') as f:
 w=csv.DictWriter(f,fieldnames=list(queue[0]));w.writeheader();w.writerows(queue)
def category(p):
 if '/test/' in p or '/androidTest/' in p or p.startswith(('scripts/','tools/')):return 'test-source-and-validation-support'
 if p.endswith(('.aar','.jar','.so','.keystore','.jks','.zip')):return 'binary-or-dependency-artifact'
 if p.endswith(('.kt','.java','.cpp','.c','.h')):return 'application-or-library-source'
 if p.endswith(('.gradle.kts','.toml','.properties','.yml','.yaml')) or 'AndroidManifest' in p:return 'configuration-and-manifests'
 return 'resources-documents-and-other-nonsource'
counts={}
for x in rows:counts.setdefault(category(x['path']),collections.Counter())[x['semantic_status']]+=1
result=dict(batch=label,protected_total=1095,mismatches=bad,master_prefix_preserved=not any(x==old['allowed_append_only_master'] for x in bad),branch=subprocess.check_output(['git','branch','--show-current'],text=True).strip(),HEAD=subprocess.check_output(['git','rev-parse','HEAD'],text=True).strip(),original_path_counts=dict(collections.Counter(x['semantic_status'] for x in rows)),categories={k:dict(v) for k,v in counts.items()},queue_remaining=sum(x['queue_state'] in ('NOT REVIEWED','PARTIAL REVIEW') for x in queue))
(e/f'preservation-{label}.json').write_text(json.dumps(result,indent=2)+'\n')
assert not bad,bad
assert len(rows)==len(by)==768
print(json.dumps(result,indent=2))
with (r/'AUDIT-EXECUTION-LOG.md').open('a') as f:f.write(f'\n{label}: exact manual paths/sections/findings in batches/{label} report and batch-review-entries.json; protected1095 verified zero mismatches; counts {result["original_path_counts"]}. Queue refreshed, no automated semantic credit.\n')
