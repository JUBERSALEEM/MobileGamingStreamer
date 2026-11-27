#!/usr/bin/env python3
"""Optional transport of synthetic test screenshots through GitHub check metadata.

Only the six allowlisted Roborazzi test outputs are read. No device screenshots,
preferences, tokens or arbitrary paths. Originals remain in the normal artifact;
JPEG review copies never enter Git. Opt-in only: useful when artifact blob storage
is unreachable but the GitHub API is available.
"""
import base64
import io
from pathlib import Path
from PIL import Image

ROOT = Path('app/build/outputs/roborazzi')
NAMES = ('stream', 'settings', 'scenes', 'audio', 'populated_editor', 'layer_inspector')
for name in NAMES:
    path = ROOT / f'arcstream_{name}.png'
    with Image.open(path) as source:
        data = io.BytesIO()
        source.convert('RGB').save(data, format='JPEG', quality=78, optimize=True)
    encoded = base64.b64encode(data.getvalue()).decode('ascii')
    chunks = [encoded[i:i + 45000] for i in range(0, len(encoded), 45000)]
    for index, chunk in enumerate(chunks):
        print(f'::notice title=Visual review {name}::ARCSTREAM_REVIEW|{name}|{index}|{len(chunks)}|{chunk}')
