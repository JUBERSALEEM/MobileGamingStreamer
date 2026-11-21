# K2 — Source and Layer Management

Status: IMPLEMENTATION COMPLETE — CI PENDING (gates green, exact-HEAD CI
not yet run; PR #2 stays open).
Scope: reusable source registry + scene-local placements + explicit
overrides + baked delivery. No K3–K10 work (no free transform, gestures,
inspector, groups, orientation profiles, themes, live-apply, widgets-as-sources).

## 1. Model: sources own content, layers are placements

- `StreamSceneSource(id, name, kind, text, mediaUri, implicit)`
  (`scene/SceneSources.kt`): one reusable identity. CLOCK/TIMER carry no
  content (time renders live); TEXT carries text (blank renders absent);
  IMAGE/VIDEO carry a URI (absent renders absent).
- `StreamSceneLayer` gains three additive fields (defaults preserve every
  existing call site): `sourceId` (blank = standalone legacy),
  `overrideText` / `overrideUri` (null = inherit from the source).
- Resolution order per placement: **override → source content → embedded
  fallback** (the pre-K2 `text` / `imageUri` fields, which now serve as
  the never-corruptible fallback). Blank refs, dangling refs, and
  kind-mismatched refs all degrade to the embedded fallback — never throw,
  never blank a layer that has fallback content.
- Overrides are EXPLICIT: editing a linked placement writes the override,
  never the shared source — so sharing is never accidental shared mutable
  state (identity-tested: `noAccidentalCrossSceneMutation`).

## 2. Binding: migration, healing, GC (all pure, all tested)

- `SceneSourceRegistry.bindScenes(scenes, sources)`: binds every layer,
  healing as it goes; idempotent (double-bind is stable, tested).
- Pre-K2 layers (blank `sourceId`) adopt a deterministic implicit slot
  (`implicitSourceId`, length-prefixed so the mapping is injective over
  scene/layer pairs — migration can never couple two layers to one
  source). First bind is byte-identical in rendered content (sources are
  materialized FROM the embedded fallback); repeat binds are stable (no id
  churn, no rewrites).
- Dangling refs materialize a source WITH the referenced id (stable across
  save/load); co-dangling layers with DIFFERENT fallback content heal
  independently (same id + same content still shares — see §7).
- Explicit-slot collisions and kind mismatches mint `#n` sibling slots or
  fall back to the implicit slot — a foreign record is never overwritten
  or joined.
- At the 64-source cap, unbindable layers keep rendering their embedded
  fallback and retry on the next bind (never crash, never drop content).
- GC: orphaned IMPLICIT sources are collected; explicit orphans (the user
  library) survive with zero placements.
- Deletion rule: a referenced source CANNOT be deleted (pure `deleteSource`
  returns null; UI reports the placement count); removing a placement never
  deletes its source.

## 3. Edit routing and duplication (pure helpers)

- `PlacementEdit(layer, sources)` + `editPlacementText` / `editPlacementMedia`
  / `unlinkPlacement`: one routing rule for every writer — private
  (implicit) sources update in place staying implicit; shared sources are
  left alone and the placement takes an override; unbound/dangling/
  mismatched placements (whose embedded content is what renders) write the
  embedded field. Invalid media URIs and wrong-kind edits are no-ops.
- The activity's `updateLayerText` / `updateLayerMedia` / `unlinkLayer` are
  thin wrappers over these helpers (no forked logic); the `promote` flag
  keeps private-placement edits from claiming library membership.
- Scene duplication runs `detachImplicitRefs`: explicit same-kind refs are
  KEPT (edits land in overrides, so sharing is safe AND visible), while
  implicit/dangling/mismatched refs are cleared with their overrides and
  the persist-rebind mints fresh private slots (see §7).

## 4. Store formats (additive, migratable)

- Scene codec v6 → v7: 3 appended tab fields (`sourceId`, `overrideText`,
  `overrideUri`); decode still reads v1–v7; v1–v6 layers take blank/null
  (implicit legacy, bound by the registry); encode always writes v7.
  Override decode degrades (blank → inherit, overlong text truncates,
  overlong URI → inherit) so auxiliary corruption never drops a layer.
- New key `scene_sources_v1` in the same prefs file (`sources:v1`
  tab/escape codec reusing `SceneConfigCodec` escape/unescape): structural
  decode (unknown version → none, bad rows dropped, duplicate ids
  keep-first, content stored leniently so decode never loses records).
- Load: decode → bind (materialize + heal + GC) → rewrite only when the
  repaired form differs (idempotent, migration repeat-safe; pure
  `resolveStoredSources` / `resolveSourceSave` cores are JVM-tested).

## 5. Delivery: pre-baked encoding, one render path

- `activeSceneEncoding(scenes, activeSceneId, sceneSources)` (default `=`
  `emptyList()`, so legacy callers degrade safely) bakes the active scene
  FIRST, then encodes: the service path — which carries no registry —
  resolves exactly what the editor preview shows.
- `streamableSpecs(sources)` on `StreamScene` is the same bake-then-collect
  rule; with an empty registry it equals the legacy `streamableSpecs()`.
- Editor `SceneCard` shows the baked `displayScene` (ids preserved by
  baking, so every edit callback still targets the real layer); preview ↔
  GL parity unchanged (same specs, one transform/render model).

## 6. UI (existing clay/Compose architecture)

- `SourcesCard`: create TEXT/IMAGE/VIDEO/CLOCK/TIMER, per-source expand
  (rename / edit text / replace media / place into the scene being edited),
  refcount line ("used by N placements", "auto" for implicit), delete icon
  → activity-side refcount-guarded confirmation dialog.
- `LayerRow` link controls: linked-source line (shared ×N vs auto-private),
  "edits override for this scene only" hint, override-active row with
  CLEAR, UNLINK (KEEP CONTENT) for shared/dangling, and LINK TO SHARED
  SOURCE candidates (same-kind only).
- Media pickers keep the permission-first order and route through the same
  helpers for replace-source vs retarget-placement.

## 7. Verification findings (found during K2 read-back, fixed in-milestone)

- F1 implicit-duplication coupling: duplicating a scene first kept implicit
  refs, coupling two layers to one private source (silent cross-scene
  mutation on the next keystroke). Fixed with `detachImplicitRefs` (§3);
  regression test `duplicatedSceneCopiesStayIndependent`.
- F2 co-dangling heal joining: two layers dangling on one id healed from
  different fallback content into ONE shared source. Fixed with
  `healedThisBind` tracking (§2); tests `coDanglingLayersHealIndependently`
  (different content → independent) and `coDanglingLayersShareWhenContentIdentical`.
- Both fixes are pure-registry + covered by JVM tests; no forked logic.
- Negative control: sabotaging `resolvePlacement` to always degrade trips
  exactly the 8 bake-dependent tests (then restored; gates re-greened).

## 8. Tests and gates

- New `SceneSourceRegistryTest`: 64 tests (registry CRUD/caps/names,
  bind/heal/GC/idempotence, resolution order, edit/unlink/promote,
  duplicate-detach, codec v7 round-trip + v1–v7 migration, store
  resolvers, delivery baking, no-cross-scene-mutation).
- Structural pins: 8 version pins bumped v6→v7 (mechanical: version token +
  3 appended tabs; garbage matrix extended to v7-malformed + v8-unknown;
  every round-trip equality assertion retained) and the delivery pin
  strengthened to the 3-arg `activeSceneEncoding(scenes, activeSceneId,
  sceneSources)`. No test weakened.
- Gates: 787/787 kotlinc 2.1.20 (npm) + 787/787 kotlinc 2.2.20 (K222);
  38 main + 41 test files.
- Budgets unchanged: no render-thread I/O added (registry is pure;
  persistence stays on the existing prefs path); J5 budgets hold.
- Device validation still PENDING (reference device unavailable).
