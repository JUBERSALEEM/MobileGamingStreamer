# Crash/hang/recovery

MediaProjection onStop handled by session-token-gated service callback ends shared capture; new user consent is required through legitimate start flow. No authorization reuse/new VD workaround. Capture read error and missing-frame deadline stop outputs and release asynchronously; transport retries use separate generations and finite budgets. Old destination callbacks are discarded.

Teardown waits render owner and native presentation workers before shared-resource destruction; retained native resources during a stuck driver call prevent use-after-free, but shutdown could remain blocked. Cannot both promise bounded cleanup and destroy still-referenced native resources. Physical driver hang/process restart remains unresolved.

Prior native pbuffer-window fixture crashed; later SurfaceTexture-backed native-window fixture passed. Exact driver cause not established; historical failure retained in phase4.8. Context loss is terminal, not a demonstrated recovered pipeline. A generic render-worker RuntimeException maps INTERNAL; diagnostic preserves shared component/stage rather than claiming two codec failures.

New regression fixes only indefinite deadline renewal across resizes. Repeated start/stop under active GPU work, projection revocation during resize, stale callback after endpoint retirement, resource exhaustion and real endpoint rejection remain integration gates. No error suppression or blanket catch-and-continue added.
