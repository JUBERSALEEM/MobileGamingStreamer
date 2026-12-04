#!/usr/bin/env python3
"""Collect only numeric/fixed-name pipeline dumps; no logcat, keys or screenshots.

Start a diagnostic APK broadcast normally, then run this on an ADB-connected host.
It neither starts a stream nor grants capture consent. Baseline without the probe
must be measured with Perfetto/receiver tooling; absence is an error, not zero FPS.
"""
import argparse
import pathlib
import re
import subprocess
import time


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--package', default='com.jubersaleem.mobilegamingstreamer.debug')
    parser.add_argument('--seconds', type=int, default=600)
    parser.add_argument('--output', type=pathlib.Path, required=True)
    args = parser.parse_args()
    if not re.fullmatch(r'com\.jubersaleem\.mobilegamingstreamer(?:\.debug)?', args.package):
        parser.error('unexpected package')
    if not 5 <= args.seconds <= 1800:
        parser.error('seconds must be 5..1800')
    command = ['adb', 'shell', 'dumpsys', 'activity', 'service',
               args.package + '/com.jubersaleem.mobilegamingstreamer.capture.RtmpBroadcastService',
               'pipeline-probe']

    def dump(action=None):
        result = subprocess.run(command + ([action] if action else []), capture_output=True,
                                text=True, timeout=15, check=True)
        # Do not persist unfiltered Android service dumps or error output.
        lines = [line.strip() for line in result.stdout.splitlines()
                 if line.strip().startswith(('video-pipeline-probe ', 'resources=', 'Summary(', 'gcRuntime=', 'sharedTransportCounters='))]
        if not any('video-pipeline-probe enabled=' in line for line in lines):
            raise RuntimeError('Probe unavailable. Confirm the diagnostic APK and an active broadcast service.')
        return '\n'.join(lines)

    args.output.parent.mkdir(parents=True, exist_ok=True)
    enabled = False
    try:
        dump('enable')
        enabled = True
        started = time.monotonic()
        with args.output.open('x', encoding='utf-8') as out:
            out.write('Pipeline diagnostic samples; event rates are stage-specific, not receiver FPS.\n')
            for _ in range((args.seconds + 4) // 5):
                time.sleep(5)
                sample = dump()
                if 'video-pipeline-probe enabled=true' not in sample:
                    raise RuntimeError('Probe was disabled/reset; do not combine sessions.')
                out.write(f'\nelapsedSeconds={time.monotonic() - started:.3f}\n{sample}\n')
                out.flush()
                if out.tell() > 4 * 1024 * 1024:
                    raise RuntimeError('Bounded report size exceeded')
    finally:
        if enabled:
            dump('disable')


if __name__ == '__main__':
    main()
