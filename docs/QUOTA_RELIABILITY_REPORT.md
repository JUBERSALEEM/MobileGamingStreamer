# MGS — FINAL RELIABILITY, YOUTUBE API QUOTA OPTIMIZATION & S25 ULTRA VALIDATION — ENGINEERING REPORT

Date: 2026-11-25 · Branch `arena/335c0c6e-mobilegamingstreamer`
Start commit: `985e2b6` (previous all-green tip) · End commit: `7eb8f6e`
Intermediate commit: `d005267` (quota-optimization feature commit; CI red on 4 AGP-scope compile errors — see §18)

Every claim below carries an evidence label: **[Source inspected]**, **[Unit tested]**, **[Robolectric tested]**, **[AGP build verified]**, **[Emulator verified]**, **[Physical-device verified]**, **[Real YouTube verified]**, **[Real RTMP receiver verified]**. Nothing is labelled above the level actually achieved.

---

## 1. Scope and change control

- Same branch throughout; no force-push, no merges, no branch switches. History: `985e2b6 → d005267 → 7eb8f6e`. **[Source inspected: `git log`]**
- No dependency added; no encoder change; no behavior change without defect evidence. The RTMP engine, 1440p60 pipeline, Custom RTMP, dual-output, auth/audio/chat/overlays are untouched except the files listed in §2. **[Source inspected: `git diff 985e2b6..7eb8f6e --stat`]**
- No release, tag, publish or deploy was performed (none requested). **[Source inspected: no `git tag`, no release workflow artifacts]**
- No scope expansion, no broadcast-mutation call added in manual RTMP mode, no new endpoints beyond the inventory in §5.

## 2. Files changed (start → end)

12 files, +956 / −182. **[Source inspected]**

| File | Change |
|---|---|
| `direct/YouTubeSessionTelemetry.kt` | NEW (252 lines): stats-pacing policy, discovery policy, failure policy, session ledger |
| `direct/DirectStatsPace.kt` | DELETED (replaced by mode-aware policy) |
| `direct/DirectStats.kt` | +`actualEndMs` parse; +`statsFromItem` unit-testable parser; same ONE combined `videos.list` |
| `direct/YouTubeDirectApi.kt` | +`listActiveBroadcasts` (`broadcastStatus=active&mine=true&maxResults=50`) |
| `capture/RtmpBroadcastService.kt` | worker loop mode-aware; lifecycle poll retired; ledger + quota latch; Studio discovery; manual-poll & set-mode actions; quota status extras |
| `overlay/FloatingControlService.kt` | footer quota counter + stats-age/stale line; REFRESH STATS button |
| `StudioPages.kt` / `AppShell.kt` / `MainActivity.kt` | stats-mode option group; `StudioUiState.statsModeLabel`; persistence (`yt_stats_mode`) |
| `direct/YouTubeSessionTelemetryTest.kt` | NEW: 14 tests |
| `direct/DirectStatsPaceTest.kt` | DELETED (with its subject) |
| `capture/PhaseNStructureTest.kt` | re-anchored for the rewritten worker loop |

## 3. Root causes addressed

1. **Fixed-pacing stats could not adapt to quota pressure** (`DirectStatsPace` = blind 15s/30s/90s ladder): replaced with a policy object that reads mode, consecutive soft failures and an explicit quota-exhausted latch. **[Source inspected + Unit tested]**
2. **External broadcast end cost a second API call per cycle** (`pollDirectLifecycleOnce` polled `liveBroadcasts.list` every ~30s just to learn the broadcast ended): the SAME combined `videos.list` response already carries `liveStreamingDetails.actualEndTime`, so the lifecycle poll was deleted and external-end detection rides the stats response. **[Source inspected + Unit tested]**
3. **Discovery was unbounded and RTMP-coupled**: Studio broadcast discovery now runs once per session, bounded (5 attempts, 60s apart), gated on YouTube authorization, deterministic broadcast pick, honest give-up message — and it can never start/stop/restart RTMP. **[Source inspected + Unit tested]**
4. **Quota spend was invisible**: a session ledger now counts only wire-reaching requests with official costs, surfaced in status extras, persisted prefs, and the overlay footer. **[Source inspected + Unit tested]**
5. **AGP-scope compile errors invisible to the JVM harness** (§18): `statsModeLabel` had been added to `StudioActions` instead of `StudioUiState`; the discovery gate used a newline before `is` (invalid Kotlin) and an unqualified `ChatProviderId`. Fixed in `7eb8f6e`. **[AGP build verified]**

## 4. GO LIVE / STANDBY verification (carried forward, unchanged)

- Silent-auth-loop and status-collision fixes verified present at `7eb8f6e` (unchanged code, regression tests still green). **[Source inspected + Unit tested]**
- Phase chain GO LIVE → validation → auth → provisioning → consent → RTMP → LIVE unchanged; failure phases surface actionable status; STOP clears state and timers; retry is a clean new attempt; overlay-permission handling cannot overwrite stream status. **[Source inspected + Unit tested]** (structure pins in `PhaseNStructureTest` / `MasterPromptRegressionYouTubeTest`)
- STANDBY vs STARTING vs RECONNECTING vs LIVE vs PARTIAL vs ERROR remain distinct labels; no duplicate GO LIVE paths found at HEAD. **[Source inspected]**
- The earlier "chat Authorized vs authorizeSilently NeedsInteraction" contradiction was root-caused in a previous cycle and remains fixed at HEAD (regression tests green). **[Source inspected + Unit tested]**
- New this cycle: Studio discovery runs bounded and honest — when no active broadcast exists, the user sees the give-up message after 5 attempts instead of an indefinite wait. **[Source inspected + Unit tested]**

## 5. Endpoint inventory (complete, current state)

| Endpoint | Used | Mode | Purpose |
|---|---|---|---|
| `videos.list?part=liveStreamingDetails,statistics&id={cached videoId}` | yes | Direct + Custom | ONE request → viewers, total views, likes, actualStartTime, **actualEndTime (new)** |
| `liveChatMessages.list?liveChatId=…&nextPageToken=…` | yes | Direct (+Custom when chat id cached) | chat feed, server-paced |
| `liveBroadcasts.list?broadcastStatus=active&mine=true&maxResults=50` | yes | Direct | Studio discovery (≤5/session) + one-per-episode chat-id resolution |
| `channels.list?mine=true` | yes | at login | channel title, in-memory cache only |
| `liveChatMessages.insert` | yes | user sends chat from MGS | 20 units per message |
| `liveBroadcasts.insert/bind/transition`, `liveStreams.insert` | yes | **Automated YouTube-Direct only** | provisioning (never in manual RTMP mode) |
| `liveChatMessages.streamList` (gRPC) | **not used** | — | documented future optimization (§9) |
| `search.list` | **never** | — | absent from codebase **[Source inspected]** |
| `liveBroadcasts.insert/update/bind` in manual RTMP mode | **never** | — | manual mode makes zero mutation calls **[Source inspected]** |

## 6. Quota cost table (official Google costs; pinned by unit test)

**[Unit tested]** — `SessionLedger.Costs` is pinned by `theLedgerCountsActualRequestsWithOfficialCosts`.

| Method | Cost (units) |
|---|---|
| `channels.list` | 1 |
| `liveBroadcasts.list` | 1 |
| `liveStreams.list` | 1 |
| `videos.list` | 1 |
| `liveChatMessages.list` | 5 |
| `liveChatMessages.insert` | 20 |
| `liveChatMessages.streamList` | 5 **per connection** (gRPC; documented, not adopted) |
| `liveBroadcasts.insert` / `.bind` / `.transition`, `liveStreams.insert`, `videos.update`, `thumbnails.set` | 50 each |
| OAuth token refresh | 0 (not quota-billed) |

## 7. Request frequency (this cycle's effective behavior)

**[Source inspected + Unit tested]**

| Job | Frequency |
|---|---|
| Stats `videos.list` | NORMAL: 60 s (first poll 10 s after first confirmation) · BATTERY SAVER: 120 s · MANUAL: only on REFRESH STATS tap (loop parks on 1 s waits) |
| Stats after failures | 90 s after 3 consecutive soft failures; 300 s while quota-exhausted latch is set; never faster-after-failure |
| Lifecycle poll | **RETIRED** — external end comes from `actualEndTime` in the stats response (was ~1 extra `liveBroadcasts.list` per cycle) |
| Chat `list` | server `pollingIntervalMillis`, floored at 5 s, `nextPageToken` continuation |
| Studio discovery | ≤5 × `liveBroadcasts.list`, 60 s apart, once per session, only when no cached broadcast id and YouTube is authorized |
| `channels.list` | once per login, in-memory cache |
| While dashboard closed / stream stopped / app paused | stats worker dies with the session; one worker thread per session; no duplicate jobs |

## 8. Quota estimates (NORMAL mode, YouTube-Direct session)

Honest arithmetic from §6+§7 constants. Chat dominates and is server-paced; MGS cannot reduce it without `streamList` (§9). Default project quota = **10,000 units/day**, reset midnight PT.

**1 hour** — one-time ≤7 (discovery ≤5 + chat-id resolution 1 + channels 1) + stats ≈61 + chat:
- worst case (server floor 5 s): 720 × 5 = **3,600** → **≈3,668 units**
- typical (server 10–15 s): 1,200–1,800 → **≈1,270–1,870 units**

**12 hours** — one-time ≤7 + stats 720 + chat:
- worst case: 43,200 → **≈43,900 units — EXCEEDS the default 10,000/day quota**
- typical: 14,400–21,600 → **≈15,100–22,300 units — also typically exceeds 10,000/day**

**24 hours** — one-time ≤7 + stats 1,440 + chat worst 86,400 → **≈87,800 worst / ≈30,200–44,600 typical.**

Honest conclusions: (a) a long live session with an active chat will exhaust the default daily quota under `list`-polling regardless of stats pacing; (b) BATTERY SAVER halves only the stats share (≤7% of the total); (c) the real lever is `streamList` at 5 units per connection (§9); (d) when quota is exhausted, MGS parks stats at 300 s retries, keeps cached values with a stale marker, and never touches the broadcast. These estimates are arithmetic from pinned constants, not measurements on a live YouTube account — **[Real YouTube verified: NOT PERFORMED]**.

## 9. Chat transport decision: `list` retained, `streamList` documented

- `liveChatMessages.list` retained: 5 units/call, honors server `pollingIntervalMillis` (5 s floor), `nextPageToken` resume, dedup, failure-isolated. Zero new dependencies. **[Source inspected + Unit tested]**
- `liveChatMessages.streamList` exists officially (gRPC server-streaming `youtube.api.v3.V3DataLiveChatMessageService/StreamList`, 5 units per connection, `next_page_token` resume). NOT adopted: it requires a gRPC client; MGS's dependency-free HTTP stack cannot call it and adding gRPC would violate the no-unnecessary-dependencies constraint. Recorded as the future quota lever for long sessions. **No zero-quota claim is made.** **[Source inspected: official docs + codebase audit]**

## 10. Stats pacing modes

**[Source inspected + Unit tested]** — `YouTubeSessionTelemetry.statsIntervalMs(mode, softFails, quotaExhausted)`:
- `NORMAL` 60 s · `BATTERY_SAVER` 120 s · `MANUAL` null (parks until tap) · 90 s after `MAX_SOFT_FAILS=3` · 300 s quota-exhausted.
- Mode is read from prefs `yt_stats_mode`, switchable mid-session (`ACTION_SET_STATS_MODE`), persisted, shown in Studio ("Dashboard statistics polling") and applied to the live worker immediately.
- Encoder quality is never reduced for quota (separate concern). **[Source inspected]**

## 11. External-end detection (lifecycle poll retired)

`DirectStats.actualEndMs` is parsed from the SAME combined `videos.list` response; `DirectExternalEndPolicy.decide` maps it to actions; the service reacts via `handleDirectExternalCompletion` (honest stop). The per-cycle lifecycle poll (`pollDirectLifecycleOnce`) is deleted — ~120 units/hr saved. **[Source inspected + Unit tested + structure pin]**

## 12. Studio broadcast discovery

**[Source inspected + Unit tested]**
- Trigger: first confirmation of a Direct/RTMP session without a cached broadcast id, YouTube account authorized (`ChatDeviceAuth.State.Authorized` gate).
- Bounded: 5 attempts, 60 s apart (`DISCOVERY_MAX_ATTEMPTS` / `DISCOVERY_INTERVAL_MS`), then an honest give-up status.
- Deterministic multi-broadcast pick: filter `live|starting` → earliest `actualStartMs` → lexicographic id tie-break.
- Feeds the dashboard only; never creates/updates/binds; never restarts RTMP; RTMP-independent (works without RTMP credentials).

## 13. Failure handling matrix

**[Source inspected + Unit tested]** — `failureAction(httpCode, reason)`:

| Condition | Action | Message distinguishes | Broadcast effect |
|---|---|---|---|
| 401 | RETRY_WITH_FRESH_TOKEN (once, no loop) | auth failure visible | none |
| 403 `quotaExceeded` | SLOW_RETRY_KEEP_CACHE (300 s) | "quota" | none |
| 403 other | STOP_PERMISSIONS | "permission" (never "quota" — pinned) | none |
| 404 | RECOVERY_RETRY (bounded 60 s cadence) | recovery | none |
| network/transport | KEEP_CACHE_BACKOFF | connection | none |
| chat failure | independent; chat id renewal bounded | — | none |

Ledger counts only wire-reaching requests (API-error responses count; transport failures do not — Google never saw them). **[Unit tested]**

## 14. RTMP-isolation proof

- Discovery worker posts status text only; stats/chat failures map to actions in §13, none of which call `stopBroadcast`. **[Source inspected]**
- `PhaseNStructureTest.transitionsAndStatsAreBestEffort` pins that the stats-worker segment contains no broadcast stop; the only automated stop path is `handleDirectExternalCompletion` (YouTube ended the broadcast — external fact, from `actualEndTime`), plus explicit user STOP. **[Unit tested / structure pin]**
- Emulator smoke workflow green at `7eb8f6e`. **[Emulator verified]** (session mechanics, not a real receiver)
- A real RTMP receiver test was NOT performed. **[Real RTMP receiver verified: NOT PERFORMED]**

## 15. Floating dashboard preservation

Viewers, likes, comments/chat, total views, duration/timestamps all unchanged in source of truth; now augmented with: quota units/requests counter, last-update age via `statsAt`, stale marker, REFRESH STATS button. Last valid values are retained through failures (cache survives; age line turns stale). **[Source inspected + Unit tested (policy) + Emulator verified (smoke)]**

## 16. UI changes this cycle

- Overlay footer: "YouTube API: N units · M requests" + stats age/stale line; REFRESH STATS above OPEN APP SETTINGS. **[Source inspected]**
- Studio setup: "Dashboard statistics polling" option group (NORMAL / BATTERY SAVER / MANUAL) with persistence; MainActivity threads the label through `StudioUiState.statsModeLabel` and dispatches `ACTION_SET_STATS_MODE` to a live session. **[Source inspected + AGP build verified]**

## 17. Test inventory and results

- **JVM harness (unit + Robolectric-mixed, 212 classes): 2413 passed / 0 failed** — final run on the committed tree, rc=0. Previous baseline 2399 → +14 from the new `YouTubeSessionTelemetryTest` (mode pacing, discovery decision/bounds/determinism, failure matrix, ledger costs, combined-response parse including `actualEndTime`, external-end policy). **[Unit tested]**
- `DirectStats.statsFromItem` extracted and unit-tested through the real `JsonLite` parser (no fake parser). **[Unit tested]**
- Structure pins re-anchored: `transitionsAndStatsAreBestEffort` (3 consecutive green runs). **[Unit tested]**
- OAuth/GO LIVE/discovery/stats/chat suites from earlier cycles remain green. **[Unit tested]**
- Test-type labeling maintained; no test weakened or deleted except `DirectStatsPaceTest` (deleted WITH its subject — replacement covers the behavior). **[Source inspected]**

## 18. CI / build / lint / APK / signing / emulator

- First push `d005267`: **CI red** — Development CI failed at *Run unit tests*; Emulator workflow failed at *Build debug APK*. Root cause (annotations API): 4 AGP-scope compile errors invisible to the JVM harness — `AppShell.kt:927 unresolved statsModeLabel` (param added to `StudioActions` instead of `StudioUiState`), `RtmpBroadcastService.kt:996 unresolved ChatProviderId` + invalid newline-before-`is` (997). This is exactly the known harness limitation; it fired as predicted.
- Fix commit `7eb8f6e`: Development CI **45942996318 ✓** (build, signingReport, unit tests, lint) and Android Emulator Smoke Tests **45942996314 ✓**. **[AGP build verified + Emulator verified]**
- APK+signing: signingReport step green; no new signing config. **[AGP build verified]**
- Physical S25 Ultra build/install: NOT PERFORMED. **[Physical-device verified: NOT PERFORMED]**

## 19. Physical-device and real-service validation status

| Check | Status |
|---|---|
| S25 Ultra Tests A–F (GO LIVE, STANDBY recovery, overlay, chat, quota UI, STOP/retry) | **PENDING — no physical device in this sandbox** |
| Real YouTube account end-to-end (scopes, discovery, chat, quota counter against real responses) | **PENDING — [Real YouTube verified: NOT PERFORMED]** |
| Real RTMP receiver end-to-end (Custom RTMP 1440p60 into a real ingest) | **PENDING — [Real RTMP receiver verified: NOT PERFORMED]** |
| Daily-quota reality vs §8 arithmetic on a live stream | **PENDING** |

All device-facing claims in this report stop at "emulator verified"; nothing above is asserted as device-verified.

## 20. Limitations and future work

1. Chat is the quota-dominant cost and is server-paced; without `streamList`, long sessions can exhaust 10,000 units/day (§8). Future: adopt gRPC `streamList` when a gRPC dependency is acceptable (5 units/connection), or document a chat-off mode.
2. `streamList` quota behavior (per-connection billing, resume semantics) is documented from official sources, not measured — **[Real YouTube verified: NOT PERFORMED]**.
3. Quota estimates are arithmetic from pinned constants; the ledger's on-device counter is the source of truth per session but has not been read on a physical device.
4. GO-LIVE phase logic was verified unchanged (§4) but the S25-Ultra interactive checklist remains pending by design — device claims are never made without the device.
5. No release/tag/publish; no store-readiness claim is implied by green CI.
