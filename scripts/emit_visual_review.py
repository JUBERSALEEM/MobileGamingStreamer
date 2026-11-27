#!/usr/bin/env python3
"""Opt-in GitHub review checks containing only synthetic Roborazzi JPEG copies.
Original PNG artifacts stay unchanged; no image is committed. Check output.text
is used because Actions annotations truncate at 4096 bytes and ten per step.
"""
import base64
import io
import json
import os
import urllib.request
from pathlib import Path
from PIL import Image

ROOT = Path('app/build/outputs/roborazzi')
NAMES = ('stream', 'settings', 'scenes', 'audio', 'populated_editor', 'layer_inspector')
for name in NAMES:
    with Image.open(ROOT / f'arcstream_{name}.png') as source:
        data = io.BytesIO()
        source.convert('RGB').save(data, format='JPEG', quality=78, optimize=True)
    encoded = base64.b64encode(data.getvalue()).decode('ascii')
    chunks = [encoded[i:i + 58000] for i in range(0, len(encoded), 58000)]
    for index, chunk in enumerate(chunks):
        payload = dict(name=f'UI review {name} {index + 1}', head_sha=os.environ['REVIEW_SHA'],
            status='completed', conclusion='neutral', output=dict(title=f'Synthetic screenshot: {name}',
            summary='Review transport only, not a visual acceptance result. Original PNG is in the source run artifact.',
            text=f'ARCSTREAM_REVIEW|{name}|{index}|{len(chunks)}|{chunk}'))
        request = urllib.request.Request(f"https://api.github.com/repos/{os.environ['GITHUB_REPOSITORY']}/check-runs",
            data=json.dumps(payload).encode(), headers={'Authorization': 'Bearer ' + os.environ['GH_TOKEN'],
            'Accept': 'application/vnd.github+json', 'Content-Type': 'application/json'}, method='POST')
        with urllib.request.urlopen(request) as response:
            result = json.load(response)
        print(f"Review image {name}, part {index + 1}/{len(chunks)}: check {result['id']}")
