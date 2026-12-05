from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

SCRIPT = Path(__file__).resolve().parent / 'annotate_render_probe.py'


class RenderFailureAnnotationTest(unittest.TestCase):
    def test_separate_failure_details_survive_long_summary(self):
        def bundle(name, failure):
            return (f'INSTRUMENTATION_STATUS: class=synthetic.Probe\n'
                    f'INSTRUMENTATION_STATUS: stack={failure}\n'
                    f'INSTRUMENTATION_STATUS: test={name}\n'
                    f'INSTRUMENTATION_STATUS_CODE: -2\n')
        with tempfile.TemporaryDirectory() as directory:
            Path(directory, 'instrumentation.txt').write_text(bundle('first', 'first failure') +
                bundle('second', 'second failure') + 'FAILURES!!!\n')
            result = subprocess.check_output([sys.executable, str(SCRIPT), directory], text=True)
        details = [line for line in result.splitlines() if 'title=Synthetic test failure detail' in line]
        self.assertEqual(2, len(details))
        self.assertIn('synthetic.Probe.first', details[0])
        self.assertIn('first failure', details[0])
        self.assertIn('synthetic.Probe.second', details[1])
        self.assertIn('second failure', details[1])


if __name__ == '__main__':
    unittest.main()
