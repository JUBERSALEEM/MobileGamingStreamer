# K5 — Advanced Layer Organization

Status: SHIPPED (899 unit tests green both gates at push time).

## 1. Goal

Complete placement organization: duplicate, delete, stepwise +
jump reorder, lock/unlock, show/hide — with clear visual states,
locked layers rejecting every geometry edit, source identity
preserved across all operations, and everything persisted.

## 2. Model — `scene/SceneLayerOrg.kt` (NEW, pure)

- `isEditable` (lock gates geometry, never selection), `toggleLock`.
- `moveLayer` (stepwise; the activity's long-standing rule, now
  pure + tested — unknown ids and edges are persist-identical
  no-ops), `moveLayerToEdge` (jump to front/back), `insertAfter`.
- `duplicateLayer`: fresh id, same geometry/content/visibility,
  explicit same-kind refs KEPT (override-safe sharing), implicit/
  dangling/mismatched refs shed via the K2 detach rule (the
  persist-rebind mints fresh private slots — duplicates never
  couple to the original's private source), lock cleared (a locked
  copy would be a trap).
- Groups deliberately NOT modeled: the flat z-normalized list is
  the single ordering truth shared by resolve, preview, GL, and
  delivery; nested membership would need ordering/render surgery
  across all four. The conditional K5 item stays deferred with
  this rationale — no half-model.

## 3. Codec v9 + `locked` field

One appended `locked` field (24 total; "true"/"false" like
`enabled`): v1–v8 decode unlocked, v9 garbage degrades to
unlocked (auxiliary — never drops). Lock is EDITOR-ONLY: it never
enters specs, resolve, GL, or delivery (a locked layer streams
exactly like an unlocked one — structurally pinned). Legacy pins
bumped mechanically (10× prefix v8→v9, 6× identity token +
`\tfalse`, unknown-future marker v9→v10, 3 test renames, K4's
no-bump pin evolved into the v9 pin); nothing weakened.

## 4. Wiring

- Activity: `duplicateLayer` (cap-guarded, fresh id, insert-after,
  persist→rebind), `toggleLayerLock`, `moveLayerToEdge`, plus
  `moveLayer` re-implemented as a thin pure delegate. Delete
  (`removeLayer`) untouched — and structurally pinned to never
  touch `sceneSources` (explicit orphans survive per K2).
- Editor: lock toggle + `locked` badge in the row header, DUPLICATE
  + TO FRONT/BACK in the expanded organize row, canvas edit gate
  (locked-hit drags pan; handles hidden; tap still selects),
  inspector read-only note for locked layers. Selection state =
  canvas ring + inspector + auto-expanded row (K4).
- Threading: three new actions activity → AppShell `StudioActions`
  → page → card → list → row (mirrors `onMoveLayer` exactly).

## 5. Tests — `SceneLayerOrgTest.kt` (NEW, 24 tests)

Gate (editable/locked/toggle), stepwise (front/back/edge+unknown
no-ops), jumps (front/back/no-ops), insert (after/missing),
duplicate (geometry/content/visibility, unlocked start, explicit
kept + override-safe edit, implicit shed, dangling/mismatch shed,
rebind independence with shared content), delete-keeps-source,
explicit refcount increment, v9 round-trip, v1–v8→unlocked
migration (+ v8 keeps transform, v1–v7 identity), v9 garbage
degrades, 3 structural pins (activity+editor wiring, lock out of
render/delivery, delete never touches sources).

## 6. Verification record (exact-HEAD `1eb3c92`)

- 899/899 both local gates (kotlinc 2.1.20 + 2.2.20).
- Negative control: sabotaging `duplicateLayer` to skip the detach
  tripped exactly the 3 shed/rebind tests (restored identical;
  gates re-greened).
- Exact-HEAD dual CI SUCCESS, first try: Development `44985611191`
  + Android `44985614889`.
- In-CI attestation: SHA-256
  `2b3e01a64af7b0a5f6ed4f569d5f3cf97eceb6bdbb667a0b33b58588fb860847`,
  apksigner 0 (cert `9d385472…`, unchanged), zipalign 0,
  byte-equal true, DEX 3 files 195100 methods max 65345/dex,
  aapt 0.5.23/30/min29/target36.
- Emulator/device behavior PENDING (no local SDK; device rules
  unchanged).
