"""Require exact native capture/graphics tests, not merely one successful test.

Parses `am instrument -r -w` status bundles. Hardware-capacity skips are
allowed only for the three explicit encoder-admission probes, never capture.
No pixels, application logs or destination data are retained in the summary.
"""
import json
from pathlib import Path
import sys

PREFIX = 'com.jubersaleem.mobilegamingstreamer.capture.'
REQUIRED = {
    (PREFIX + 'IndependentProjectionStartupTest', name)
    for name in (
        'landscapeCaptureStartsWhenInitialSceneSizeIsPortrait',
        'portraitCaptureStartsWhenInitialSceneSizeIsLandscape',
        'repeatedPortraitAndLandscapeConsentStartupAndTeardown',
        'repeatedNativeDisplayResizeResumesFreshAcquisition',
        'repeatedNativeResizeWithChangingPixelsResumesFreshAcquisition',
    )
} | {
    (PREFIX + 'IsolatedEncoderSurfaceTest', 'fencedPixelsAndBlockedPresentationDoNotStopSiblingOrProducer')
}
REQUIRED.add((PREFIX + 'EncodedProjectionFreshnessTest', 'changingProjectionPixelsSurviveOrientationAndTwoEncodedCanvases'))
# Explicitly enumerate both same-named tests: class identity matters.
REQUIRED |= {
    (PREFIX + cls, 'independentLandscapePortraitGpuScenesResizeAndRetireWithoutBlackFrames')
    for cls in ('DirectSceneGpuTest', 'DestinationSceneGpuTest')
}
OPTIONAL_CAPACITY = {
    (PREFIX + 'EncoderWorkloadStartupTest', name)
    for name in ('landscape1440p60RepeatedStartStop', 'portrait1440p60RepeatedStartStop',
                 'landscapeAndPortrait1440p60ConcurrentAllocation')
}


def verify(text):
    if 'FAILURES!!!' in text or 'INSTRUMENTATION_FAILED' in text or 'OK (' not in text:
        raise ValueError('Instrumentation runner did not report successful completion')
    bundle = {}
    results = {}
    for line in text.splitlines():
        if line.startswith('INSTRUMENTATION_STATUS: '):
            key, separator, value = line[len('INSTRUMENTATION_STATUS: '):].partition('=')
            if separator:
                bundle[key.strip()] = value.strip()
        elif line.startswith('INSTRUMENTATION_STATUS_CODE: '):
            code = int(line.split(':', 1)[1].strip())
            if code in (0, -1, -2, -3, -4):
                identity = (bundle.get('class'), bundle.get('test'))
                if not all(identity):
                    raise ValueError('Terminal test status missing class/test identity')
                if identity in results:
                    raise ValueError('Duplicate terminal test status: ' + str(identity))
                if code in (-1, -2):
                    raise ValueError('Native test failed: ' + str(identity))
                if code in (-3, -4) and identity not in OPTIONAL_CAPACITY:
                    raise ValueError('Mandatory/unknown native test skipped: ' + str(identity))
                results[identity] = code
            bundle = {}
    missing = (REQUIRED | OPTIONAL_CAPACITY) - results.keys()
    if missing:
        raise ValueError('Expected native tests not executed: ' + str(sorted(missing)))
    return dict(passed=sum(code == 0 for code in results.values()),
                skipped=sum(code in (-3, -4) for code in results.values()), failed=0,
                mandatoryPassed=len(REQUIRED))


if __name__ == '__main__':
    summary = verify(Path(sys.argv[1]).read_text())
    print('::notice title=Instrumentation counts::' + json.dumps(summary))
