"""Bounded checks-API diagnostics for synthetic test output, not device screenshots."""
import base64
import pathlib
import sys

root = pathlib.Path(sys.argv[1])

def annotation(title, message):
    # Checks annotations truncate at 4096 characters in this environment.
    message = message[:3900].replace('%', '%25').replace('\r', '%0D').replace('\n', '%0A')
    print(f'::notice title={title}::{message}')

text = root / 'instrumentation.txt'
if text.exists():
    raw = text.read_text()
    results = {}
    test_class = test_name = ''
    for line in raw.splitlines():
        if line.startswith('INSTRUMENTATION_STATUS: class='):
            test_class = line.split('=', 1)[1].rsplit('.', 1)[-1]
        elif line.startswith('INSTRUMENTATION_STATUS: test='):
            test_name = line.split('=', 1)[1]
        elif line.startswith('INSTRUMENTATION_STATUS_CODE:'):
            code = line.rsplit(':', 1)[1].strip()
            if test_name and code != '1':
                results[test_class + '.' + test_name] = 'PASS' if code == '0' else 'FAIL (' + code + ')'
    summary = '\n'.join(f'{name}: {result}' for name, result in results.items())
    errors = '\n'.join(dict.fromkeys(line for line in raw.splitlines()
                                    if 'Exception:' in line or 'Error:' in line))[:900]
    annotation('Compositor instrumentation summary', summary + '\n' + errors + '\n' + raw[-1000:])

log = root / 'logcat.txt'
if log.exists():
    lines = [line for line in log.read_text(errors='replace').splitlines()
             if 'MGS-SceneGL' in line and any(x in line for x in ('geometry ', 'compositor ready', 'failed'))]
    annotation('Compositor native geometry tail', '\n'.join(lines)[-3800:])
    # Synthetic emulator process only. Bound crash diagnostics so native projection failures
    # remain inspectable when external artifact hosts cannot be reached.
    crash = [line for line in log.read_text(errors='replace').splitlines()
             if any(marker in line for marker in ('FATAL EXCEPTION', 'Fatal signal',
                 'AndroidRuntime', 'crash_dump', 'backtrace:', 'SIGSEGV', 'SIGABRT',
                 'OutOfMemoryError', 'ReferenceScene'))]
    if crash:
        annotation('Synthetic projection crash diagnostics', '\n'.join(crash)[-3800:])

emitted = 0
for image in sorted(root.glob('*-overlay-*.png')):
    # Larger/full-resolution PNGs remain in the artifact, not truncated base64.
    # Names are exclusively produced by the synthetic pixel test classes.
    data = image.read_bytes()
    if data.startswith(b'\x89PNG\r\n\x1a\n') and len(data) <= 2700 and emitted < 3:
        annotation('Synthetic compositor PNG', image.name + ' ' + base64.b64encode(data).decode())
        emitted += 1
