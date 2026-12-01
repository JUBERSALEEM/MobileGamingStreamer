"""Measurements from supplied screenshot, NOT a decoded video or generated mockup.
Requires numpy/opencv-python-headless. Usage: python pixel_forensics.py screenshot.jpg
Coordinates are for the supplied 3120x1440 Chrome screenshot only.
No image output is created; emits hashes and numerical evidence.
"""
import hashlib
import json
import sys
from pathlib import Path

import cv2
import numpy as np

path = Path(sys.argv[1])
image = cv2.imread(str(path))
if image is None or image.shape[:2] != (1440, 3120):
    raise SystemExit("Expected original supplied 3120x1440 Chrome screenshot")
roi = image[600:1100, 1100:1700]
gray = cv2.cvtColor(roi, cv2.COLOR_BGR2GRAY)
_, _, stats, _ = cv2.connectedComponentsWithStats((gray > 30).astype("uint8"))
components = [(int(x + 1100), int(y + 600), int(w), int(h), int(area))
              for x, y, w, h, area in stats[1:] if area > 500]
if len(components) != 1:
    raise SystemExit(f"Ambiguous patch detector: {components}")
x, y, w, h, area = components[0]
patch = image[y:y+h, x:x+w]
# Compare only the left game strip, outside the overlaid browser window.
# Background and streamed patch need not have been captured at the same instant.
template = cv2.cvtColor(patch[8:195, 4:72], cv2.COLOR_BGR2GRAY)
base = cv2.cvtColor(image[:, :940], cv2.COLOR_BGR2GRAY)
best = None
for scale in np.linspace(.135, .175, 161):
    reference = cv2.resize(base, None, fx=scale, fy=scale, interpolation=cv2.INTER_AREA)
    if min(reference.shape[0] - template.shape[0], reference.shape[1] - template.shape[1]) < 0:
        continue
    _, score, _, location = cv2.minMaxLoc(cv2.matchTemplate(reference, template, cv2.TM_CCOEFF_NORMED))
    if best is None or score > best[0]:
        best = (score, float(scale), location)
if best is None:
    raise SystemExit("No correspondence candidates")
score, scale, (mx, my) = best
print(json.dumps({
    "screenshot": path.name,
    "sha256": hashlib.sha256(path.read_bytes()).hexdigest(),
    "image_size": [3120, 1440],
    "patch_xywh": [x, y, w, h],
    "threshold": 30,
    "patch_nonblack_component_pixels": area,
    "left_strip_match_correlation": score,
    "source_to_patch_scale": scale,
    "inferred_source_patch_xywh_approx": [(mx-4)/scale, (my-8)/scale, w/scale, h/scale],
    "interpretation": "Supports approximately top-left 1440x1440 game region, not the whole 3120x1440 game merely scaled down",
    "limits": "Screenshot-space, JPEG, manually chosen search ROI/strip; similarity is not frame identity or a measurement of encoded dimensions, EGL size, source matrix or active route"
}, indent=2))
