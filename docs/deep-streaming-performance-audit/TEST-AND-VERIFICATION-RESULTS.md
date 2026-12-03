# Verification ledger

New mission starting commit446340c; runtime checkpointcef7f6a. Local focused suite **99 passed/0failed** including three new CaptureFreshnessDeadline tests, raw log evidence/focused-tests.log. git diff --check PASS before checkpoint. No previous test deleted/weakened. New real-projection test requires four unequal VD resizes each followed by acquisition within7s (shorter than production10s), live capture worker, and no observed frame-deadline/latch-failure event. No conditional hardware skip for this capture-only test.

Exact-source Android/full suites/lint/package/emulator/native results PENDING new CI. Preceding source10ea1b0 tests and APK are documented in ../phase-4.8/REPORT.md and MUST NOT be substituted for this checkpoint. New workflow includes IndependentProjectionStartupTest (two existing initial orientation tests plus new repeated resize) in addition to prior native classes.

Physical workload/performance/AV/thermal/receiver testing PENDING; generic policy tests are not substitutes. The added native resize test has no encoders/endpoints and uses synthetic pre34 size-entry requests on real platform VD/ST; it proves acquisition only, not encoder propagation or true selected-app orientation behavior. Additional coverage required before mission acceptance.
