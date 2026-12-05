"""Strictly verify the selected emulator compositor/instrumentation suite.

A runner exit code or footer alone cannot prove the intended tests ran. Require
all selected class-and-method identities, a pass for each, and no failure/skip,
duplicate, missing identity, unexpected test, or contradictory footer.
"""
import re
import sys
from pathlib import Path

CAPTURE = 'com.jubersaleem.mobilegamingstreamer.capture.'
SCENE = 'com.jubersaleem.mobilegamingstreamer.scene.'
DIAGNOSTICS = 'com.jubersaleem.mobilegamingstreamer.diagnostics.'

REQUIRED = {
    (CAPTURE + 'EncodedProjectionFreshnessTest', 'changingProjectionPixelsSurviveOrientationAndTwoEncodedCanvases'),
} | {
    (CAPTURE + 'IndependentProjectionStartupTest', name) for name in (
        'landscapeCaptureStartsWhenInitialSceneSizeIsPortrait',
        'portraitCaptureStartsWhenInitialSceneSizeIsLandscape',
        'repeatedPortraitAndLandscapeConsentStartupAndTeardown',
        'repeatedNativeDisplayResizeResumesFreshAcquisition',
        'repeatedNativeResizeWithChangingPixelsResumesFreshAcquisition',
    )
} | {
    (CAPTURE + cls, 'independentLandscapePortraitGpuScenesResizeAndRetireWithoutBlackFrames')
    for cls in ('DirectSceneGpuTest', 'DestinationSceneGpuTest')
} | {
    (SCENE + 'SceneCompositorPixelTest', name) for name in (
        'portraitMiddleThirdWidth', 'landscapeGameCoversCanvas',
        'landscapeThroughLibraryRenderer', 'portraitBottomThirdCover',
        'oneHundredCompositorStartStopCycles', 'portraitFillCoversCanvas',
        'landscapeGradedThroughLibraryRenderer', 'livePreviewReadbackKeepsBroadcastViewportAndUprightPixels',
        'portraitThroughLibraryRenderer', 'portraitGradedThroughLibraryRenderer',
        'portraitTopThirdFit', 'portrait2kThroughLibraryRenderer', 'landscape2kThroughLibraryRenderer',
        'bitmapOverlayHasUprightRows',
    )
} | {
    (SCENE + 'ProjectionCapturePixelTest', name)
    for name in ('realLandscapeProjectionCoversOutput', 'realPortraitProjectionCoversOutput')
} | {
    (SCENE + 'LocalSceneDesignerServiceTest', 'preBroadcastCaptureRendersReferenceSceneAndReleasesOwnership')
} | {
    (DIAGNOSTICS + 'StreamIncidentTest', name)
    for name in ('streamReportPersistsRedactedAndClears', 'oversizedIncidentIsBoundedAndLatestWins',
                 'crashTakesPriorityOverStreamIncident')
}


def verify(text):
    if 'FAILURES!!!' in text or 'INSTRUMENTATION_FAILED' in text:
        raise ValueError('Instrumentation runner reported failure')
    footer = re.search(r'^OK \((\d+) tests?\)\s*$', text, re.MULTILINE)
    if not footer or int(footer.group(1)) != len(REQUIRED):
        raise ValueError('Missing or contradictory successful runner footer')
    bundle = {}
    results = {}
    for line in text.splitlines():
        if line.startswith('INSTRUMENTATION_STATUS: '):
            key, sep, value = line[len('INSTRUMENTATION_STATUS: '):].partition('=')
            if sep:
                bundle[key.strip()] = value.strip()
        elif line.startswith('INSTRUMENTATION_STATUS_CODE: '):
            code = int(line.split(':', 1)[1].strip())
            if code in (0, -1, -2, -3, -4):
                identity = (bundle.get('class'), bundle.get('test'))
                if not all(identity):
                    raise ValueError('Terminal test status missing identity')
                if identity in results:
                    raise ValueError('Duplicate terminal test status: ' + str(identity))
                if code != 0:
                    raise ValueError('Test failed or skipped: ' + str(identity))
                results[identity] = code
            bundle = {}
    missing = REQUIRED - results.keys()
    extra = results.keys() - REQUIRED
    if missing or extra:
        raise ValueError('Test inventory mismatch: missing=' + str(sorted(missing)) + ' unexpected=' + str(sorted(extra)))
    return len(results)


if __name__ == '__main__':
    try:
        count = verify(Path(sys.argv[1]).read_text())
    except (ValueError, OSError) as error:
        print('::error::Emulator instrumentation verification failed: ' + str(error))
        sys.exit(1)
    print(f'::notice::All {count} required emulator compositor/incident tests passed; this is not physical-device or receiver certification.')
