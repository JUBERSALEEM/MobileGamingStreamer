#!/usr/bin/env python3
"""Inventory callback references, not a substitute for interaction/device tests."""
import argparse, re
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer'
# Historical aliases: explicitly superseded, not silently removed features.
ALIASES = {
 'onQualityChange': 'Per-destination quality is edited through onSaveDestinationProfile; global quality must not drive the encoder.',
 'onFpsChange': 'Per-destination FPS is edited through onSaveDestinationProfile.',
 'onOrientationChange': 'Per-destination output orientation is edited through onSaveDestinationProfile; scene orientation has its own action.',
 'onDirectTitleChange': 'onMetadataChange persists title and direct_title together.',
 'onDirectPrivacyChange': 'onMetadataChange persists privacy and direct_privacy together.',
 'onDestinationChange': 'Multi-output selection supersedes the single legacy destination picker.',
 'onSaveDestination': 'onAddCustomDestination/onUpdateCustomDestination supersede the single legacy record save.'
}
def inventory():
 s=(SRC/'ArcstreamWiring.kt').read_text().split('data class StudioActions(',1)[1].split('\ndata class ',1)[0]
 actions=re.findall(r'val (on\w+)\s*:',s)
 files=[p for p in SRC.rglob('*.kt') if p.name not in ('MainActivity.kt','ArcstreamWiring.kt') and not any(x in p.parts for x in ['capture','direct','diagnostics','destinations'])]
 return [(a,[(str(p.relative_to(SRC)),i) for p in files for i,line in enumerate(p.read_text().splitlines(),1) if re.search(r'\bactions\.'+a+r'\b',line)]) for a in actions]
def report():
 rows=inventory();missing=[a for a,hits in rows if not hits and a not in ALIASES]
 out=['# ARCSTREAM UI wiring audit','', 'This is a callback-reference inventory, NOT proof that every control is reachable or correct. Interaction tests and human/device checks remain necessary.','',f'- Contracts: {len(rows)}',f'- Referenced by new UI: {sum(bool(h) for _,h in rows)}',f'- Explicit legacy aliases: {sum(not h and a in ALIASES for a,h in rows)}',f'- Missing references: {len(missing)}','', '| Action | New UI evidence / disposition |','|---|---|']
 for a,h in rows:out.append('| `'+a+'` | '+('; '.join(f'`{p}:{n}`' for p,n in h) if h else ALIASES.get(a,'**MISSING**'))+' |')
 (ROOT/'docs/ARCSTREAM_WIRING_AUDIT.md').write_text('\n'.join(out)+'\n')
 return missing
if __name__=='__main__':
 ap=argparse.ArgumentParser();ap.add_argument('--check',action='store_true');args=ap.parse_args()
 missing=report();print(f'{len(missing)} missing non-legacy callback bindings');print('\n'.join(missing))
 if args.check and missing:raise SystemExit(1)
