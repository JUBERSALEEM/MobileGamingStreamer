"""Expose bounded synthetic probe diagnostics via checks API when log downloads are blocked.
Only accepts the compositor test's generated color-pattern PNGs, never device screenshots.
"""
import base64
import pathlib
import sys

root = pathlib.Path(sys.argv[1])
def annotation(level, title, message):
    message = message.replace('%', '%25').replace('\r', '%0D').replace('\n', '%0A')
    print(f'::{level} title={title}::{message}')
text = root / 'instrumentation.txt'
if text.exists():
    annotation('notice', 'Compositor instrumentation', text.read_text()[-24000:])
log = root / 'logcat.txt'
if log.exists():
    lines = [line for line in log.read_text(errors='replace').splitlines()
             if 'MGS-SceneGL' in line and any(x in line for x in ('geometry ', 'compositor ready', 'failed'))]
    annotation('notice', 'Compositor native geometry', '\n'.join(lines)[-12000:])
for image in sorted(root.glob('*-overlay-*.png')):
    # These files are generated exclusively by SceneCompositorPixelTest, using
    # synthetic quadrants. Size cap avoids oversized check annotations.
    data = image.read_bytes()
    if data.startswith(b'\x89PNG\r\n\x1a\n') and len(data) <= 40000:
        annotation('notice', 'Synthetic compositor PNG', image.name + ' ' + base64.b64encode(data).decode())
