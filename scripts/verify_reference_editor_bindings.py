#!/usr/bin/env python3
"""Audit pinned editor callbacks against the host boundary, not runtime certification."""
from pathlib import Path
import re
root = Path(__file__).resolve().parents[1]
editor = (root / 'scene-engine/src/main/java/com/arcstream/studio/ui/components/SceneEditorScreen.kt').read_text()
host = (root / 'scene-engine/src/main/java/com/jubersaleem/mobilegamingstreamer/sceneengine/SceneEngineEditor.kt').read_text()
start = editor.index('internal fun SceneEditorScreen(')
end = editor.index('\n) {', start)
required = set(re.findall(r'\b(on\w+)\s*:', editor[start:end]))
provided = set(re.findall(r'\b(on\w+)\s*=', host))
missing = sorted(required - provided)
if missing:
    raise SystemExit('Unwired reference callbacks: ' + ', '.join(missing))
print(f'Verified {len(required)} reference editor callbacks are bound by the host. Source audit only.')
