# Scene Layout Plan — Streamlabs/OBS-pattern upgrade (planned work)

*Status: PLAN ONLY — nothing in this document is implemented yet. This is the
agreed roadmap for upgrading the app's scene engine to work like OBS /
Streamlabs Desktop, so scenes feel familiar to any streamer who has used
those tools. Do not treat any section here as a claim about shipped code.*

## Where the scene engine is today (0.5.38)

The app already has: scenes (stored, limited sets), scene themes,
static overlay layers per scene (with caps), a live scene switch
(`updateScene`, H8) that rebuilds IN_PLACE or swaps sources without
touching capture/encoder/RTMP, orientation lanes, and the Scenes hub
with an editor. What it does NOT have: OBS-style source list ordering,
per-source visibility toggles, transitions beyond the current setting,
stingers, preview/program (Studio Mode), or graphics-layer groups.

## The Streamlabs/OBS pattern (reference model)

1. **Scene = ordered list of sources.** Each source has: type (game
   capture / window / image / text / browser widget / audio / camera),
   z-order, position, scale, rotation, visibility (eye toggle), and
   its own filters. Order = draw order, top of list draws on top.
2. **Sources are shared.** The same source can appear in several
   scenes; muting or moving it in one place is reflected everywhere
   (a shared "Gameplay" capture, a shared "Facecam").
3. **Transitions** between scenes: cut, fade, slide, and **stinger**
   (a short fullscreen video/animation that plays over the switch).
   The active transition is per-scene-switchable.
4. **Studio Mode (preview → program):** the next scene is composed
   and edited in PREVIEW while the live PROGRAM keeps streaming; an
   explicit "Take Live" applies the swap. This is the single biggest
   professional-experience gap in any mobile scene editor.
5. **Widgets as sources** (Streamlabs' differentiator): chat box,
   alerts, follower/donation goals, polls — each a source with its own
   theme URL and placement, renderable over the game.
6. **Audio mixing per scene:** per-source audio (mic, desktop, game)
   with per-scene mutes and ducking — separate from the video layer.

## Upgrade roadmap (each step shippable, in order)

- **S1 — Source ordering + visibility (foundation).** Scene editor
  gains a reorderable source list (drag handles) with per-source eye
  toggles. The live IN_PLACE rebuild renders sources strictly in list
  order. No new capture types — existing overlay layers become
  sources.
- **S2 — Shared sources.** A source registry keyed by stable ids; a
  scene references sources instead of owning copies. Migration: import
  existing per-scene layers as owned sources, dedupe by id.
- **S3 — Transitions.** Cut (today's behaviour) + fade (alpha ramp of
  the two composed scenes over N frames, GPU-friendly) + slide. A
  per-scene transition setting; the H8 swap path composes both scenes
  during the transition window, then tears down the old one.
- **S4 — Studio Mode (preview/program).** The scene composer already
  renders offscreen-capable; add a preview pipeline that composes the
  candidate scene while the program source keeps feeding the encoder.
  "Take live" triggers the existing swap. Never blocks the encoder.
- **S5 — Chat/overlay widget sources.** The floating chat renderer is
  repackaged as a scene source type (chat box with theme variants),
  plus alert/goal widgets fed by the existing stats bus. Each is just
  another source in the ordered list (S1 pays off here).
- **S6 — Graphics layers/groups.** Named groups (frame, banner,
  webcam) with group-level visibility/scale; a group is a source whose
  children are sources. Enables "overlay packs" import/export.
- **S7 — Stinger transition.** A short video (webm/animated) decoded
  off the encoder path, overlaid during S3 switches. Last because it
  needs a decoder + frame-scheduling budget guard (never stall the
  60 fps encoder).

## Performance guardrails carried through every step

- The encoder/RTMP path is never touched by scene edits (the H8
  contract stays: no prepare/release in the switch path).
- Scene composition stays under one frame budget: measure before
  promotion; a transition that would drop encoder fps is refused with
  a reason (same honesty rules as the rest of the app).
- Every structure pin for the new pieces follows the established
  pattern: pure logic unit-tested, AGP-only surfaces pinned by source
  structure tests, and every device claim labelled NOT DEVICE VERIFIED
  until the user confirms on a phone.
