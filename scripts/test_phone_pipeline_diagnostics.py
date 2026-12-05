"""Source integration/security guards only; not runtime UI, exporter or FPS tests."""
from pathlib import Path
import unittest
import xml.etree.ElementTree as ET
ROOT = Path(__file__).resolve().parents[1]
APP = ROOT / 'app/src/main'
JAVA = APP / 'java/com/jubersaleem/mobilegamingstreamer'

class PhonePipelineDiagnostics(unittest.TestCase):
    def test_diagnostics_page_exposes_record_save_and_share(self):
        self.assertIn('PipelineDiagnosticsCard()', (JAVA / 'DiagnosticsPage.kt').read_text())
        card = (JAVA / 'PipelineDiagnosticsCard.kt').read_text()
        for token in ('PipelineRecording.start(context)', 'PipelineRecording.stop()',
                      'CreateDocument("application/json")', 'Intent.ACTION_SEND',
                      'FLAG_GRANT_READ_URI_PERMISSION', 'Dispatchers.IO', 'revokeUriPermission'):
            self.assertIn(token, card)

    def test_report_provider_exposes_only_specific_cache_directory(self):
        ns = '{http://schemas.android.com/apk/res/android}'
        manifest = ET.parse(APP / 'AndroidManifest.xml').getroot()
        providers = manifest.findall('application/provider')
        provider = next(p for p in providers if p.get(ns + 'authorities') == '${applicationId}.pipeline-reports')
        self.assertEqual('false', provider.get(ns + 'exported'))
        self.assertEqual('true', provider.get(ns + 'grantUriPermissions'))
        paths = ET.parse(APP / 'res/xml/pipeline_report_paths.xml').getroot()
        self.assertEqual(1, len(paths))
        self.assertEqual('cache-path', paths[0].tag)
        self.assertEqual('pipeline-reports/', paths[0].get('path'))

    def test_sampling_is_bounded_explicit_and_not_a_frame_loop_export(self):
        source = (JAVA / 'diagnostics/PipelineRecording.kt').read_text()
        for token in ('records.size >= 120', 'elapsed >= 3600', '}, 30, 30, TimeUnit.SECONDS)', 'Probe.configure(false)',
                      'scheduleWithFixedDelay', 'shutdownNow()', 'if (worker != null) return',
                      'installedBaseApkSha256', 'JSONObject.NULL', 'value in setOf('):
            self.assertIn(token, source)
        self.assertNotIn('outputsLine', source)
        self.assertNotIn('sanitizeDiagnosticText', source)  # no arbitrary string/log export in the first place
        self.assertNotIn('error.message', source)

if __name__ == '__main__':
    unittest.main()
