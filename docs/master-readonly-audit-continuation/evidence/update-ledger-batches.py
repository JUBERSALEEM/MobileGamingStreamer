"""Audit-only ledger updates. Entries are manually authored after actual reading, not inferred coverage."""
from pathlib import Path
import csv,json,hashlib,collections
ROOT=Path(__file__).resolve().parents[1]
p=ROOT/'PATH-COVERAGE.csv'
rows=list(csv.DictReader(p.open()))
updates=json.loads((ROOT/'evidence/batch-review-entries.json').read_text())
lookup={x['path']:x for x in updates}
fields=list(rows[0])
for k in ['file_type_purpose','review_batch','reviewed_sections_symbols','important_callers_dependencies','findings_or_no_finding','remaining_work','evidence_reference','prior_review_status','reviewed_content_sha256']:
 if k not in fields:fields.append(k)
conversion={'FULL CONTENT REVIEW':'FULL REVIEW','PARTIAL SOURCE REVIEW':'PARTIAL REVIEW','NOT REVIEWED':'NOT REVIEWED'}
for r in rows:
 if not r.get('prior_review_status'):r['prior_review_status']=r['semantic_status']
 r['semantic_status']=conversion.get(r['semantic_status'],r['semantic_status'])
 if r['path'] in lookup:
  d=lookup[r['path']];r['semantic_status']=d['status']
  for k in ['file_type_purpose','review_batch','reviewed_sections_symbols','important_callers_dependencies','findings_or_no_finding','remaining_work','evidence_reference']:r[k]=d[k]
  r['reviewed_content_sha256']=hashlib.sha256(Path(r['path']).read_bytes()).hexdigest() if Path(r['path']).exists() else 'DELETED'
 else:
  r.setdefault('file_type_purpose',r['purpose_behavior']);r.setdefault('review_batch','PRE-B01 — historical scope, not recertified')
  r.setdefault('reviewed_sections_symbols',r['purpose_behavior'] if r['semantic_status']!='NOT REVIEWED' else 'No substantive source review')
  r.setdefault('important_callers_dependencies',r['callers_runtime_relationships']);r.setdefault('findings_or_no_finding','See original scope notes; no blanket no-finding conclusion')
  r.setdefault('remaining_work',r['risk_tests_remaining']);r.setdefault('evidence_reference',r['evidence'])
assert len(rows)==768 and len({r['path'] for r in rows})==768
with p.open('w') as f:
 w=csv.DictWriter(f,fieldnames=fields);w.writeheader();w.writerows(rows)
counts=collections.Counter(r['semantic_status'] for r in rows)
(ROOT/'evidence/live-coverage-counts.json').write_text(json.dumps(dict(counts),indent=2)+'\n')
print(dict(counts))
print('Batch entries outside original768 (tracked as supplemental, NOT counted):',*[k for k in lookup if k not in {r['path'] for r in rows}],sep='\n')
