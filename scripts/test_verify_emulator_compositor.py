import unittest
from verify_emulator_compositor import REQUIRED, verify


def status(identity, code):
    cls, test = identity
    return (f'INSTRUMENTATION_STATUS: class={cls}\n'
            f'INSTRUMENTATION_STATUS: test={test}\n'
            f'INSTRUMENTATION_STATUS_CODE: {code}\n')


def fixture():
    return ''.join(status(item, 1) + status(item, 0) for item in sorted(REQUIRED)) + f'OK ({len(REQUIRED)} tests)\n'


class VerifyEmulatorCompositorTest(unittest.TestCase):
    def test_complete_suite(self):
        self.assertEqual(28, verify(fixture()))

    def test_missing_test_cannot_hide_behind_footer(self):
        with self.assertRaisesRegex(ValueError, 'inventory mismatch'):
            verify(fixture().replace(status(sorted(REQUIRED)[0], 0), ''))

    def test_failure_and_skip_are_rejected(self):
        for code in (-1, -2, -3, -4):
            with self.subTest(code=code), self.assertRaisesRegex(ValueError, 'failed or skipped'):
                verify(fixture().replace(status(sorted(REQUIRED)[0], 0), status(sorted(REQUIRED)[0], code)))

    def test_duplicate_and_unexpected_rejected(self):
        for item in (sorted(REQUIRED)[0], ('example.Class', 'example')):
            with self.assertRaises(ValueError):
                verify(fixture() + status(item, 0))

    def test_missing_identity_failure_or_bad_footer_rejected(self):
        for suffix in ('INSTRUMENTATION_STATUS_CODE: 0\n', 'FAILURES!!!', 'INSTRUMENTATION_FAILED'):
            with self.assertRaises(ValueError):
                verify(fixture() + suffix)
        with self.assertRaisesRegex(ValueError, 'footer'):
            verify(fixture().replace('OK (28 tests)', 'OK (27 tests)'))


if __name__ == '__main__':
    unittest.main()
