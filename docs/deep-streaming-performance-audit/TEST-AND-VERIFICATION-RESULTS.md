# Verification ledger

New mission starting commit446340c; runtime checkpointcef7f6a. Local focused suite **99 passed/0failed** including three new CaptureFreshnessDeadline tests, raw log evidence/focused-tests.log. git diff --check PASS before checkpoint. No previous test deleted/weakened. New real-projection test requires four unequal VD resizes each followed by acquisition within7s (shorter than production10s), live capture worker, and no observed frame-deadline/latch-failure event. No conditional hardware skip for this capture-only test.

Exact-source Android/full suites/lint/package/emulator/native results PENDING new CI. Preceding source10ea1b0 tests and APK are documented in ../phase-4.8/REPORT.md and MUST NOT be substituted for this checkpoint. New workflow includes IndependentProjectionStartupTest (two existing initial orientation tests plus new repeated resize) in addition to prior native classes.

Physical workload/performance/AV/thermal/receiver testing PENDING; generic policy tests are not substitutes. The added native resize test has no encoders/endpoints and uses synthetic pre34 size-entry requests on real platform VD/ST; it proves acquisition only, not encoder propagation or true selected-app orientation behavior. Additional coverage required before mission acceptance.

## Preserved failures and corrections during this mission

- CI47116839469/sourcecef7f6a: compile/package/signature/install/launch PASS; repeat step blocked before assertions by Robolectric native-runtime download HTTP429. Full suites did not run. Native3PASS/3FAIL/3assumption skips: landscape consent button inaccessible in viewport (two tests), portrait no callbacks (one). Not a clean run.
- CI47118568849/source9bd1ae7: chat20iterations/80tests/0fail/0skip; full app2776/1failure/0errors/0skips, scene231/0/0/0, RTMP67/0/0/0. Failing CaptureResizeRegressionTest line22 was an exact-source-string assertion requiring unconditional assignment to the old captureWaitStartedMs on every resize—the behavior corrected by this mission. Assertion updated to verify the new freshness.resized wiring PLUS actual unchanged-deadline behavior and absence of deadline-starving continue; every other assertion retained. This is an intentional contract update, not hidden green. Additional focused harness now executes this full existing test class as well: **103PASS**, pipeline214PASS (separate/overlapping).
- Enlarged native hierarchy identified Android15 landscape system consent as a scrollable SystemUI dialog: warning fills visible viewport and affirmative control is below it. Fixture now scrolls that exact system-owned view to the actual affirmative button, preserving real consent. No appops grants/token reuse/test skips. Keep-screen-on alone did not fix those failures. Native acquisition outcome after actual consent remains to be measured.
- A continuous resize stream also bypassed deadline evaluation through early continue; corrected in463cd9e, source-wiring regression explicitly rejects that branch. No deadline inflation.
- Superseded candidate runs463cd9e/11de554/a3e5875 canceled or concurrency-replaced; do not infer verification from them. Final intended source5c2c35a, CI47121488248.

Some first extracted raw native text was cut by annotation count limits; `retry-native-raw.txt` is an EXCERPT, not a complete raw log. Complete native output remains in run47118568849's emulator artifact. New extraction emits compact native statuses/counts before verbose records to avoid annotation exhaustion.

## Run47121488248/source5c2c35a — build green, native FAIL

- PASS Android compile/package/signature, installed/launch Status:ok/live PID,20forcedchatiterations80tests0fail0skip, app2776/0/0/0, scene231/0/0/0, RTMP67/0/0/0, lint.
- Native **5PASS/1FAIL/3assumption skips**. Both real-projection orientation startups pass. Repeated resize fails fourth540x960; no claim of repaired resize path. Exact annotations and compact raw statuses under evidence/final-*.json. CI overall FAIL.
- APK source5c2c35a SHA d5d1d5493a253ccf80df86e21090c86d2270201c6da625506564961ffa8659aa is superseded by ongoing investigation, not a verified fixed release.
- Added request-source coalescing regression brings focused suite104PASS (13classes), pipeline214PASS independently. Next intended candidate6f2bc72/run47125133006 includes unchanged static test and a new moving-pixel arm, plus bounded failure lifecycle trace. Source4c237df run47125020936 explicitly canceled as superseded before final verification; no pass inferred.

## Run47125133006/source6f2bc72 — explicit false-failure diagnosis

Android full app2777/0/0/0, scene231/0/0/0, RTMP67/0/0/0,20chatiterations80tests0fail0skip, compile/package/signature/lint/install/launch PASS. Native6PASS/1FAIL/3SKIP. Static case expected a superseded fallback size while trace proves2400x1080 application and acquisition; moving arm passes. `evidence/moving-comparison.json` preserves trace and counts. Overall run FAIL retained. Next c8e7c58/run47128850713 corrects native stimulus to actual platform orientation changes rather than concurrently fighting authoritative bounds. No production buffer workaround introduced. This expectation change is disclosed explicitly, with the supporting fresh-frame trace; it is not proof that the phone incident is fixed.

## Run47128850713/sourcec8e7c58 — real orientation failure retained

Android app2777/0/0/0,scene231/0/0/0,RTMP67/0/0/0,chat80/0/0/0,compile/package/signature/lint/install/launch PASS. Native6PASS/1FAIL/3SKIP: initial orientation cases and repeated STATIC real rotations pass; repeated MOVING real rotations fails after applied2400x1080, pending arrival19/acquisition18. No superseded-size ambiguity in this failure. Overall FAIL. Source2d2dcb8 corrects pending-notification loss and strengthens both rotation arms to12transitions each. Local focused107PASS; final intended run47132165079 pending. Historical statuses/stack preserved in evidence/orientation-native.json and real-orientation-extracted.json.

## Final exact-source result:47132165079/source2d2dcb8 — SUCCESS

| Gate | Result |
|---|---|
| Compile production/instrumentation and affected modules | PASS |
| Full app unit suite |2780tests/0fail/0error/0skip|
| Full scene-engine |231/0/0/0|
| Full RTMP transport |67/0/0/0|
| Original chat class20forced repetitions |80tests/0fail/0skip|
| Lint (app, scene-engine, RTMP) |PASS|
| APK signature/package/version |PASS|
| Emulator install / Activity Status:ok / live PID |PASS|
| Native instrumentation |7PASS/0FAIL/3assumption skips|
| Local focused pure policies |107PASS/0FAIL,14classes|
| Local pipeline harness |214PASS/0FAIL,25classes|

Native passes: two initial real projection/orientation cases, STATIC12real rotations, MOVING12real rotations, fenced stalled-consumer/sibling/pixel-integrity case, two independent GPU scene resize/retire cases. Each requested rotation requires actual Android content requester, matching-orientation size application, then real acquisition within unchanged7s; engine alive, no deadline/read-failure event. Capture fixture uses NO encoder/network, so this does not prove capture-to-real-encoder/receiver performance. Three encoder1440p60 capacity cases are assumption skips due to absent capable hardware codec; never count them as passes.

Separate explicitly scoped UNIT selections from final current-junit.json (overlap; do not sum): EGL/render/scene/mailbox1097; capture resize/freshness14; encoder/group/profile/routing104; thermal15; AV/audio/clock/drift89; RTMP/transport/delivery-isolation97. Each0fail/0error/0skip. Selector terms/class counts preserved in delivery-extracted.json and evidence workflow. Class-name census is not comprehensive native/device subsystem certification.

Evidence retrieval dispatch47133937441 targets EXACT47132165079 (push47133941051 instead used its historical default; not used as delivery evidence). Source2d2dcb8 was compiled and packaged before instrumentation; later commits are evidence/documents only. All historical failures above remain failures; no old APK substituted.
