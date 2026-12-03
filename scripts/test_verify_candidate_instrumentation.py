import unittest
from verify_candidate_instrumentation import REQUIRED, OPTIONAL_CAPACITY, verify


def result(identity, code):
    cls, test = identity
    return (f'INSTRUMENTATION_STATUS: class={cls}\n'
            f'INSTRUMENTATION_STATUS: test={test}\n'
            f'INSTRUMENTATION_STATUS_CODE: {code}\n')


def fixture(capacity_code=-3):
    return ''.join(result(i, 1) + result(i, 0) for i in sorted(REQUIRED)) + ''.join(
        result(i, 1) + result(i, capacity_code) for i in sorted(OPTIONAL_CAPACITY)) + 'OK (10 tests)\n'


class CandidateInstrumentation(unittest.TestCase):
    def test_all_mandatory_pass_and_capacity_skips_are_visible(self):
        self.assertEqual(dict(passed=7, skipped=3, failed=0, mandatoryPassed=7), verify(fixture()))

    def test_real_capacity_success_is_not_reported_as_skip(self):
        self.assertEqual(10, verify(fixture(0))['passed'])

    def test_one_pass_cannot_hide_missing_capture_suite(self):
        with self.assertRaisesRegex(ValueError, 'not executed'):
            verify(result(next(iter(REQUIRED)), 0) + 'OK (1 test)')

    def test_capture_skip_fails_even_with_successful_runner_footer(self):
        text = fixture().replace(result(sorted(REQUIRED)[0], 0), result(sorted(REQUIRED)[0], -3))
        with self.assertRaisesRegex(ValueError, 'skipped'):
            verify(text)

    def test_duplicate_test_cannot_substitute_for_another_class(self):
        with self.assertRaisesRegex(ValueError, 'Duplicate'):
            verify(fixture() + result(sorted(REQUIRED)[0], 0))

    def test_any_failed_native_test_is_fatal(self):
        for code in (-1, -2):
            with self.assertRaisesRegex(ValueError, 'failed'):
                verify(fixture() + result(('other.Class', 'failedTest'), code))

    def test_missing_identity_and_unknown_skip_are_fatal(self):
        with self.assertRaisesRegex(ValueError, 'identity'):
            verify(fixture() + 'INSTRUMENTATION_STATUS_CODE: 0\n')
        with self.assertRaisesRegex(ValueError, 'skipped'):
            verify(fixture() + result(('other.Class', 'skippedTest'), -4))

    def test_no_success_footer_and_runner_failure_are_fatal(self):
        for text in (fixture().replace('OK (10 tests)', ''), fixture() + 'INSTRUMENTATION_FAILED', fixture() + 'FAILURES!!!'):
            with self.assertRaisesRegex(ValueError, 'completion'):
                verify(text)


if __name__ == '__main__':
    unittest.main()
