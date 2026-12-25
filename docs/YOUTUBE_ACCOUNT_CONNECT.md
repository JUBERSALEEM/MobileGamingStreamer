# Why Google/YouTube sign-in does not connect the account

This is the developer-facing companion to the 0.5.26 fix set. It lists the
actual failure modes that produced "I logged into Google but YouTube is not
connected", how each one is now detected, and what (if anything) still needs a
human outside the app.

The short version: **most of these were app bugs, but one is a Google Cloud
Console registration that only the project owner can do.** Start at §1.

---

## 1. The OAuth Android client is not registered for this build (the one you must do)

The app is *backendless*: `AuthorizationClient` sends **no OAuth client ID**.
Play services identifies the app by its **package name + signing-certificate
SHA-1** and looks that pair up among the Android OAuth clients of the Google
Cloud project that owns the account being picked. If that pair is not
registered, `authorize()` fails with `ApiException: 10` (DEVELOPER_ERROR) and
**no account can ever connect** — for every user, on every build.

The error message in the app now names the identity verbatim:

```
Google sign-in misconfigured for this build (error 10):
package=com.jubersaleem.mobilegamingstreamer sha1=FB:37:…:CD:49 must be registered.
```

The same line is breadcrumbed to the diagnostics report before every attempt
(`youtube silent package=… sha1=…`), so the exact value is available from the
phone (Tools → diagnostics) without adb or logcat.

### Console steps (project owner)

1. Google Cloud Console → **APIs & Services → Credentials**.
2. On the project that owns the OAuth consent screen the account will use.
3. **Create credentials → OAuth client ID → Android** for *each* row:

   | Package name                             | SHA-1 | SHA-256 |
   |------------------------------------------|-------|---------|
   | `com.jubersaleem.mobilegamingstreamer`       | `FB:37:E9:28:27:B4:00:E5:32:40:DE:76:DE:0B:67:78:8B:3E:CD:49` | `9D:38:54:72:FD:3F:F3:9A:EA:1F:79:25:E7:08:80:8E:9C:1A:18:69:B8:49:24:6D:16:F3:4F:B5:79:97:4E:3B` |
   | `com.jubersaleem.mobilegamingstreamer.debug` | same SHA-1 | same SHA-256 |

   Both rows are needed because the debug build has `applicationIdSuffix = ".debug"`
   while the `release` build uses the unsuffixed application ID; both are signed
   by the **same pinned public development key** (`debug-signing/debug.keystore`,
   certificate subject `C=US, O=Android, CN=Android Debug`). This release variant
   is a development-signed build, **not** a Google Play production identity. If
   an owner-supplied `playRelease` upload/Play App Signing certificate is used,
   its own SHA-1/SHA-256 must be registered as an additional Android OAuth client
   for `com.jubersaleem.mobilegamingstreamer` — the development fingerprints will
   not match it.

4. Enable **YouTube Data API v3** on the same project (otherwise sign-in
   succeeds but every call answers `accessNotConfigured`).
5. Add the Google account as a **test user** on the OAuth consent screen while
   the app is in "Testing", or the flow may be blocked outright.

OAuth scopes requested in source (`ChatAndroidWiring.kt:170-171`,
`YouTubeChatApi.kt:37-38`): `https://www.googleapis.com/auth/youtube.readonly`
for chat reads and the full `https://www.googleapis.com/auth/youtube` scope for
chat sends and Direct broadcast control (this covers the older
`youtube.force-ssl` use). OAuth consent screen publishing/testing status,
authorized test users, and API quota are owner-side Cloud Console settings.

> If the app is ever signed with a **different** key (e.g. a Play App Signing
> key), that SHA-1 must be registered too. `SigningIdentity.kt` reads the
> *installed* certificate, so the diagnostics line is always the truth.

---

## 2. What was fixed in code

| # | Symptom | Root cause | Fix |
|---|---------|-----------|-----|
| 1 | Accounts card stuck on "connecting" / "sign in" after a successful sign-in | `CONNECTED` required `Authorized` **and** a `LIVE` chat feed; with no broadcast yet the provider parks at "waiting for your broadcast" forever | For YouTube, a recorded grant **is** the link (`AccountLinkState.kt`); Twitch keeps connection-driven mapping |
| 2 | GO LIVE asked for sign-in, then asked again on the next tap | `startProvisioning` asked for a grant while the provider was **disabled**; `interactiveGrant()` recorded the token but `reviveIfEnabled()` skips disabled providers, so no worker ever started and nothing read as connected | GO LIVE enables the provider before opening the sign-in UI, and a bounded one-shot resume finishes the GO LIVE it started (`MainActivity.awaitingYouTubeGrant`) |
| 3 | GO LIVE button stayed disabled with "Link your YouTube account first" after signing in | `canGoLive` / `goLiveBlockReason` were computed only when some unrelated mutable state changed | Re-derived every 1.5 s while the activity is shown (`authGateTick`) |
| 4 | Sign-in worked, stream started, but nothing ever went live on YouTube | Broadcasts were inserted without `contentDetails`; YouTube defaults to `enableAutoStart=false` + monitor stream **on**, so the broadcast stops at `testing` and never publishes on ingest | Insert sends go-live-now `contentDetails` (`enableAutoStart`, `recordFromStart`, monitor stream off); reuse rejects a broadcast that cannot start |
| 5 | Broadcast fields always read as defaults | `parseBool` read booleans through a **string** accessor; real JSON `true`/`false` are not strings, so both decoded to `null` | Decoded through the typed accessor (`JsonLite.Value.bool`) |
| 6 | "Sign in again" shown for an account that has no YouTube channel | `youtubeSignupRequired` / `channelNotFound` were classified as auth failures and re-linked (which changes nothing), hot-looping | New `NO_CHANNEL` state + `Kind.NO_CHANNEL`; the UI names the real fix and offers the create-channel page (Accounts, Stream card, chat panel, overlay, GO LIVE gate) |
| 7 | Disconnect reconnected itself seconds later | `unlink()` only dropped the cached token; Play services silently re-minted the same grant | Revoke at `oauth2.googleapis.com/revoke` (+ GMS fallback), newest token tracked from every grant path, silent re-auth suppressed until the user links again, worker woken so the change is visible |
| 8 | "Connecting…" forever after a permanent error | Permanent 4xx (disabled API, insufficient permission) hot-looped RECONNECTING; a self-halted loop also left a stale worker reference so the revive path could never respawn it | Halt with the exact reason, clear the worker reference, revive through the normal start path |
| 9 | Nothing to go on when sign-in failed | The status line dropped the machine reason; the OAuth registration identity was invisible | Reason always appended as `[reason]`; package + SHA-1 breadcrumbed and named in the error-10 message |
| 10 | A fresh grant was silently discarded | A shared "already completed" guard let a watchdog or a lost UI swallow the user's real grant | `deliverGrant` always wins (per-instance guard only) |

---

## 3. How to verify on a device

1. Install the build, open **Settings → Accounts & Integrations**.
2. Tap **CONNECT YOUTUBE** → the account picker must list the account.
   - *No picker / instant failure* → §1 (registration), read the error text.
3. After consent, the card must read **CONNECTED** immediately (not
   "connecting"; no broadcast needs to exist yet).
4. Tap **GO LIVE** with YouTube selected: it must provision, start the encoder,
   and the YouTube Studio broadcast must show **Live** without a manual
   transition.
5. Tap **DISCONNECT**: the card must fall back to "Connect", and a following
   CONNECT must show the consent screen again (revoked, not silently re-minted).
6. Use an account without a channel: the card must read **NO CHANNEL** with the
   create-channel action, and GO LIVE must say so instead of "link your account".

---

## 4. Verification boundary

- JVM harness in this sandbox: **1546/1546** (new `YouTubeChannelConnectTest`
  covers the mapping, halts, revive, revoke ordering, and suppress-until-link).
- `scripts/check_duplicate_imports.py` and `scripts/verify_release_readiness.py`
  pass.
- Gradle/Android SDK are unavailable here: **the APK was not built** in this
  sandbox. Run CI (or a local `./gradlew assembleDebug`) before installing.
- Everything in §1 and every step in §3 still requires the project owner / a
  physical device.
