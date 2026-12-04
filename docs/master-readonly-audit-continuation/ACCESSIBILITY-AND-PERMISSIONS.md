# Accessibility, permissions and consent

**Status: PARTIAL. Runtime service logic traced; concurrent-mic benefit/Play declarations not proved.**

## Actual service behavior

MgsMicAccessibilityService.onServiceConnected subscribes TYPE_WINDOW_STATE_CHANGED, feedbackGeneric,100ms timeout, flags0, all packages; publishes instance. XML canRetrieveWindowContent=false/isAccessibilityTool=false. onAccessibilityEvent and onInterrupt do nothing; no node/text extraction, gestures or automation. onDestroy clears same instance. isEnabled parses Settings.Secure component list exactly.

ProcessedMixAudioSource calls instance.createMicrophoneManager, returning SafeMicrophoneManager. **Same Java class does not prove no OS service effect:** Android sharing-audio-input describes accessibility-specific audio priority tied to foreground/service UI/privacy-sensitive sources. Service presence also changes source selection and preserveSpeakerPlayback DSP. Purpose stated concurrent commentary during game voice, not disability tool. Need bridge on/off matched-source/DSP comparison plus game capture configuration and policy-silenced signal. No declaration automatically grants capture of other apps' private voice.

## Disclosure and control

PermissionDisclosures/MainActivity guard Settings enablement with separate affirmative dialog and consent version/time in accept handler. Text acknowledges window-state events ignored, not nonexistent. AppShell NOT NOW and scrolling; broadcast review separate.117 structural checks cover order/strings/version storage; don't prove actual readability/no pre-consent access/Settings flow. Need human/instrumented denial and repeat-entry tests.

| Capability | Actual purpose | Required boundary |
|---|---|---|
| RECORD_AUDIO |mic AND playback capture |runtime grant before capture; game-only no physical mic activation |
| MIC FGS |physical-mic broadcast |runtime mask omitted game-only; while-in-use restrictions per OS |
| PROJECTION FGS |selected screen/app |fresh OS consent/callback/oneVD; no token reuse |
| CAMERA/CAMERA FGS |camera scene layer |optional hardware; runtime grant, cameraScene mask; adding camera while live requires review |
| OVERLAY |floating status/stop |special Settings consent; denial shouldn't fake stream failure |
| POST_NOTIFICATIONS |broadcast notification |API33 denial still must preserve required FGS visibility/stop discoverability |
| INTERNET |endpoints/API/chat |not a runtime privacy consent; secure transfer still required |
| MODIFY_AUDIO_SETTINGS |route/effects |no permission to record forbidden voice |
| BIND_ACCESSIBILITY_SERVICE |system service bind |protected exported service, explicit Settings enablement |

Signature internal-control permission and RECEIVER_NOT_EXPORTED protect dynamic controls; immutable PendingIntents. SDK merged permissions remain unknown.

## Alternatives and policy

Ordinary mic FGS+permitted playback baseline must work bridge-off; external headset/source/DSP may address acoustic problems without proving concurrency. Removing bridge is NOT authorized. Empty event handler may support event minimization proposal, not hiding subscriptions or misdeclaring disability tool.

Official non-tool policy requires separate prominent disclosure/consent plus Console declaration/demo; isn't categorical prohibition. Owner must justify technical benefit and accurate event/data purpose. https://support.google.com/googleplay/android-developer/answer/10964491?hl=en accessed2026-11-25; Android sharing guide read for service/UI rules; https://developer.android.com/develop/background-work/services/fgs/service-types for prerequisites. Exact phone/OS/game benefit and Console approval still open.

