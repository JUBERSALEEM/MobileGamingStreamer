#!/usr/bin/env python3
"""Capture real screenshots of the installed debug app on a running emulator.

Previously used by the archived standalone UI workflow (see docs/workflow-archive/). It never draws or
composes images: every PNG is an `adb exec-out screencap` of the running
application. It drives the app through its own UI (taps and back presses),
and it verifies each screen before capturing it:

* the expected screen text must be on screen (from a `uiautomator` dump);
* the UI text must be stable across two dumps;
* the framebuffer must be stable across two screencaps (no animation
  mid-frame);
* the theme must be active: the chosen ClayOptionGroup option must report
  `selected`, and the screenshot's mean luminance must match the theme.

Nothing is sent to a real account. No broadcast is started, no stream key is
read or written, and no credentials are touched. The overlay is started only by the
app's own "Floating controls" button (Settings -> Advanced Settings), with the
overlay permission granted by the workflow (`appops`). The app is force-stopped
afterwards, which removes the overlay before the next theme.

Exit status: 0 only when every required screen was captured with its marker
seen and its theme verified. The manifest is written in every case.
"""

from __future__ import annotations

import hashlib
import json
import os
import re
import shutil
import struct
import subprocess
import sys
import statistics
import time
import xml.etree.ElementTree as ET
import zlib
from datetime import datetime, timezone

PKG = os.environ.get("MGS_PACKAGE", "com.jubersaleem.mobilegamingstreamer.debug")
OUT = os.environ.get("UI_QA_OUT", "artifacts/ui-visual-qa")
SHOTS = os.path.join(OUT, "MobileGamingStreamer-UI-Screenshots")
DEBUG = os.path.join(OUT, "debug")
DUMP_REMOTE = "/sdcard/mgs_ui_qa.xml"

# Screen markers. Each entry lists text that only that page shows (taken from
# the page source). Any one of them is enough, so a single title that the
# dump does not expose does not block the capture.
# Not "Stream Diagnostics" (the Diagnostics page title differs only by case).
MARK_SETTINGS = ["Your studio, your rules", "Metadata / Broadcast Manager", "Advanced Settings"]
MARK_STREAM = ["Control centre", "Destinations, readiness and GO LIVE", "Pre-flight readiness"]
MARK_SCENES = ["Pick a scene to edit", "Collections are saved views over your scenes"]
MARK_AUDIO = ["Choose what your stream hears", "Studio voice chain"]
# Not the Settings row subtitle ("Link YouTube and Twitch to read...").
MARK_ACCOUNTS = ["Link streaming accounts to read and answer live chat.", "Twitch OAuth client ID", "Custom RTMP destinations"]
MARK_OUTPUT = ["Resolution, frame rate, orientation and bitrate are saved per destination"]
# Body text too: the page header is off-screen when the page is scrolled.
MARK_BROADCAST = ["Title and description go to YouTube.", "Description (sent to YouTube)", "Local-only presets (not sent)"]
MARK_APPEARANCE = ["Claymorphism, your way", "The choice is saved on this device"]
MARK_ADVANCED = ["Only settings the engine actually honours."]
MARK_DIAGNOSTICS = ["Measured values from the live session.", "Dropped video frames", "Stream keys, tokens and credentials are never shown here."]

# Dark/Light screens required by the approved plan (file stem -> filename).
REQUIRED = [
    "Stream", "Scenes", "Audio", "Settings", "Accounts", "OutputLayout",
    "BroadcastManager", "Appearance", "Advanced", "Diagnostics",
]
OVERLAY = ["OverlayCollapsed", "OverlayExpanded"]

records: list[dict] = []
run_meta: dict = {}
failure_sample: list[str] = []


# --------------------------------------------------------------------------
# adb / UI helpers
# --------------------------------------------------------------------------

def adb(*args: str, timeout: int = 60) -> subprocess.CompletedProcess:
    return subprocess.run(["adb", *args], capture_output=True, timeout=timeout)


def adb_text(*args: str, timeout: int = 60) -> str:
    return adb(*args, timeout=timeout).stdout.decode("utf-8", "replace")


def log(message: str) -> None:
    stamp = datetime.now(timezone.utc).strftime("%H:%M:%S")
    line = f"[{stamp}] {message}"
    print(line, flush=True)
    os.makedirs(DEBUG, exist_ok=True)
    with open(os.path.join(DEBUG, "driver-log.txt"), "a", encoding="utf-8") as fh:
        fh.write(line + "\n")


def dump_root(retries: int = 6) -> ET.Element:
    """Return the current UI hierarchy root; retries while the device is busy."""
    last = ""
    for _ in range(retries):
        adb("shell", "uiautomator", "dump", DUMP_REMOTE, timeout=45)
        text = adb_text("shell", "cat", DUMP_REMOTE, timeout=20)
        start = text.find("<hierarchy")
        if start >= 0:
            try:
                return ET.fromstring(text[start:].strip())
            except ET.ParseError as error:
                last = f"parse error: {error}"
        else:
            last = text[:200]
        time.sleep(0.7)
    raise RuntimeError(f"uiautomator dump failed ({last})")


def iter_nodes(node: ET.Element, ancestors: tuple = ()):
    yield node, ancestors
    for child in node:
        yield from iter_nodes(child, ancestors + (node,))


def bounds_of(node: ET.Element):
    m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.get("bounds", ""))
    return tuple(int(v) for v in m.groups()) if m else None


def screen_size(root: ET.Element) -> tuple[int, int]:
    width = height = 0
    for node, _ in iter_nodes(root):
        b = bounds_of(node)
        if b:
            width = max(width, b[2])
            height = max(height, b[3])
    return width, height


def texts_of(root: ET.Element) -> set[str]:
    out = set()
    for node, _ in iter_nodes(root):
        for attr in ("text", "content-desc"):
            value = node.get(attr, "")
            if value:
                out.add(value)
    return out


def norm(value: str) -> str:
    """Compose labels such as nav items and section captions are rendered with
    uppercase(), so the dump holds 'STREAM' for the label 'Stream'."""
    return value.casefold()


def as_markers(marker) -> list[str]:
    return [marker] if isinstance(marker, str) else list(marker)


def marker_label(marker) -> str:
    return " / ".join(as_markers(marker))


def contains_marker(root: ET.Element, marker) -> bool:
    values = [norm(v) for v in texts_of(root)]
    return any(norm(m) in value for m in as_markers(marker) for value in values)


def annotate(level: str, title: str, message: str) -> None:
    """Workflow annotation: readable in the run summary without the job log."""
    text = message.replace("%", "%25").replace("\r", " ").replace("\n", " ")
    print(f"::{level} title={title}::{text[:3500]}", flush=True)


def visible_sample(root: ET.Element | None, limit: int = 400) -> str:
    """Visible texts in on-screen (document) order, for failure annotations."""
    if root is None:
        return "(no dump)"
    seen: list[str] = []
    for node, _ in iter_nodes(root):
        value = (node.get("text") or node.get("content-desc") or "").strip()
        if value and value not in seen:
            seen.append(value)
    return " | ".join(seen[:limit])


def scroll_to_top(swipes: int = 6) -> None:
    """Pages keep their scroll position across navigation, so the header with
    the page's title can be off-screen. Swipe down to the top."""
    for _ in range(swipes):
        width, height = screen_size(dump_root())
        adb("shell", "input", "swipe", str(width // 2), str(int(height * 0.30)),
            str(width // 2), str(int(height * 0.92)), "300", timeout=30)
        time.sleep(0.4)


def wait_for_marker(marker, timeout: float = 20.0) -> ET.Element:
    deadline = time.time() + timeout
    root = None
    scrolled = False
    while time.time() < deadline:
        root = dump_root()
        if contains_marker(root, marker):
            return root
        if not scrolled:
            scrolled = True
            scroll_to_top()
        time.sleep(0.8)
    save_debug_dump(f"missing-{safe(marker_label(marker))}", root)
    if not failure_sample:
        failure_sample.append(f"marker {marker_label(marker)!r} missing; on screen (in order): {visible_sample(root)}")
    raise TimeoutError(f"screen marker not visible: {marker_label(marker)!r}")


def wait_stable_text(timeout: float = 20.0) -> ET.Element:
    """Two dumps in a row with the same text set = the UI has settled."""
    deadline = time.time() + timeout
    previous = None
    root = dump_root()
    while time.time() < deadline:
        time.sleep(0.6)
        root = dump_root()
        current = texts_of(root)
        if current == previous:
            return root
        previous = current
    return root


def find_nodes(root: ET.Element, text: str, exact: bool = True):
    hits = []
    wanted = norm(text)
    for node, ancestors in iter_nodes(root):
        for attr in ("text", "content-desc"):
            value = norm(node.get(attr, ""))
            if (value == wanted) if exact else (wanted in value):
                hits.append((node, ancestors))
                break
    return hits


def center(node: ET.Element) -> tuple[int, int] | None:
    b = bounds_of(node)
    return ((b[0] + b[2]) // 2, (b[1] + b[3]) // 2) if b else None


def tap_xy(x: int, y: int) -> None:
    adb("shell", "input", "tap", str(x), str(y))


CONTENT_BOTTOM = 0.86  # fraction of screen height above the bottom nav dock (the scroll area ends there)


def is_clickable(node: ET.Element, ancestors: tuple) -> bool:
    return any(n.get("clickable") == "true" for n in (node, *ancestors))


def pick_target(root: ET.Element, text: str, dock: bool):
    """Choose the element to tap.

    Clickable rows merge their children into one node, while uppercase
    section labels with the same words are plain text and are not clickable.
    So candidates come from exact and partial matches together, and a
    clickable element always wins over a plain text node."""
    _, height = screen_size(root)
    seen: set[int] = set()
    hits = []
    for hit in find_nodes(root, text, exact=True) + find_nodes(root, text, exact=False):
        if id(hit[0]) in seen or not center(hit[0]):
            continue
        seen.add(id(hit[0]))
        hits.append(hit)
    if dock:
        hits = [h for h in hits if center(h[0])[1] > 0.85 * height]
    else:
        # Content taps stay above the bottom dock (dock taps use dock=True).
        hits = [h for h in hits if 0 <= center(h[0])[1] <= CONTENT_BOTTOM * height]
    clickable = [h for h in hits if is_clickable(*h)]
    chosen = clickable or hits
    if not chosen:
        return None
    exact_case = [h for h in chosen if (h[0].get("text") or h[0].get("content-desc")) == text]
    return (exact_case or chosen)[-1 if dock else 0]


def tap_text(text: str, *, dock: bool = False, timeout: float = 20.0) -> None:
    deadline = time.time() + timeout
    while time.time() < deadline:
        target = pick_target(dump_root(), text, dock)
        if target is not None:
            x, y = center(target[0])
            tap_xy(x, y)
            return
        time.sleep(0.8)
    raise TimeoutError(f"no tappable node with text {text!r}")


def clickable_visible(root: ET.Element, text: str) -> bool:
    """A clickable element (or its merged row) carrying `text` is on screen."""
    _, height = screen_size(root)
    return any(
        center(node) is not None and 0 <= center(node)[1] <= CONTENT_BOTTOM * height
        and is_clickable(node, ancestors)
        for node, ancestors in find_nodes(root, text, exact=False)
    )


def ensure_text_visible(text: str, max_swipes: int = 8) -> None:
    """Scroll the current page until a clickable row with `text` is on screen.

    Plain text is not enough: the same words also appear in non-clickable
    header cards near the top of the page, which would stop the scroll early."""
    scroll_to_top()  # rows above the current position must be reachable too
    for _ in range(max_swipes + 1):
        root = dump_root()
        if clickable_visible(root, text):
            return
        width, height = screen_size(root)
        adb("shell", "input", "swipe", str(width // 2), str(int(height * 0.78)),
            str(width // 2), str(int(height * 0.32)), "350", timeout=30)
        time.sleep(0.8)
    raise TimeoutError(
        f"clickable row not reachable by scrolling: {text!r}; on screen: {visible_sample(dump_root(), 60)}")


def back_to(marker: str, attempts: int = 3) -> None:
    """Return to a page with BACK. BACK on the Stream root exits the app, so
    from the root the dock is used instead."""
    for _ in range(attempts):
        root = dump_root()
        if contains_marker(root, marker):
            return
        if contains_marker(root, MARK_STREAM):
            tap_text("Settings", dock=True)
        else:
            adb("shell", "input", "keyevent", "4")
        time.sleep(0.8)
    # Never raise here: callers are not all inside a try. A miss is logged and
    # the next step fails on its own (and is recorded as such).
    try:
        wait_for_marker(marker, timeout=20)
    except TimeoutError as error:
        log(f"back_to: {error}")


def go_settings() -> None:
    root = dump_root()
    if contains_marker(root, MARK_SETTINGS):
        return
    if find_nodes(root, "Settings"):
        tap_text("Settings", dock=True)
        wait_for_marker(MARK_SETTINGS)
        return
    back_to(MARK_SETTINGS)


def selected_state(root: ET.Element, option: str) -> bool | None:
    """True if the option (or an ancestor) reports it is chosen.

    ClayOptionGroup uses selectable(role = RadioButton), which Compose exposes
    as checked="true" (not selected="true"). Both are accepted."""
    matches = find_nodes(root, option)
    if not matches:
        return None
    for node, ancestors in matches:
        for candidate in (node, *reversed(ancestors)):
            if candidate.get("selected") == "true" or candidate.get("checked") == "true":
                return True
    return False


# --------------------------------------------------------------------------
# Screenshot helpers
# --------------------------------------------------------------------------

def safe(name: str) -> str:
    return re.sub(r"[^A-Za-z0-9]+", "-", name).strip("-")[:60]


def save_debug_dump(name: str, root: ET.Element | None) -> None:
    os.makedirs(DEBUG, exist_ok=True)
    if root is not None:
        ET.ElementTree(root).write(os.path.join(DEBUG, f"{safe(name)}.xml"), encoding="utf-8")
    shot = adb("exec-out", "screencap", "-p", timeout=30).stdout
    if shot:
        with open(os.path.join(DEBUG, f"{safe(name)}.png"), "wb") as fh:
            fh.write(shot)


def screencap_bytes() -> bytes:
    return adb("exec-out", "screencap", "-p", timeout=30).stdout


def stable_capture(path: str, timeout: float = 25.0) -> tuple[bytes, bool]:
    """Capture until two consecutive framebuffers match (animation settled).

    Animations that never fully settle (a pulsing LIVE dot, for example) are
    written anyway and recorded with pixel_stable=False, not failed.
    """
    deadline = time.time() + timeout
    previous = None
    data = screencap_bytes()
    stable = False
    while True:
        digest = hashlib.md5(data).hexdigest()
        if digest == previous:
            stable = True
            break
        if time.time() > deadline:
            break
        previous = digest
        time.sleep(0.5)
        data = screencap_bytes()
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as fh:
        fh.write(data)
    return data, stable


def _unfilter(ftype: int, line: bytearray, prev: bytearray, bpp: int) -> bytearray:
    """PNG scanline unfilter (filter types 0-4)."""
    if ftype == 0:
        return line
    out = bytearray(len(line))
    for i, x in enumerate(line):
        a = out[i - bpp] if i >= bpp else 0
        b = prev[i]
        if ftype == 1:
            out[i] = (x + a) & 0xFF
        elif ftype == 2:
            out[i] = (x + b) & 0xFF
        elif ftype == 3:
            out[i] = (x + ((a + b) >> 1)) & 0xFF
        elif ftype == 4:
            c = prev[i - bpp] if i >= bpp else 0
            p = a + b - c
            pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
            pred = a if (pa <= pb and pa <= pc) else (b if pb <= pc else c)
            out[i] = (x + pred) & 0xFF
        else:
            raise ValueError(f"unknown PNG filter {ftype}")
    return out


def png_mean_luminance(path: str) -> float | None:
    """Mean Rec.709 luma (0..1) of an 8-bit RGB/RGBA non-interlaced PNG.

    Pure standard library, sampled every 8th row and column. Returns None when
    the file cannot be read, so the theme check is reported as unverified."""
    try:
        with open(path, "rb") as handle:
            data = handle.read()
        if data[:8] != b"\x89PNG\r\n\x1a\n":
            return None
        pos, idat, header = 8, [], None
        while pos + 8 <= len(data):
            length = int.from_bytes(data[pos:pos + 4], "big")
            kind = data[pos + 4:pos + 8]
            body = data[pos + 8:pos + 8 + length]
            pos += 12 + length
            if kind == b"IHDR":
                header = struct.unpack(">IIBBBBB", body)
            elif kind == b"IDAT":
                idat.append(body)
            elif kind == b"IEND":
                break
        if header is None:
            return None
        width, height, depth, colour, _, _, interlace = header
        if depth != 8 or interlace != 0 or colour not in (2, 6):
            return None
        bpp = 3 if colour == 2 else 4
        raw = zlib.decompress(b"".join(idat))
        stride = width * bpp
        prev = bytearray(stride)
        total, count, index = 0.0, 0, 0
        for y in range(height):
            ftype = raw[index]
            line = bytearray(raw[index + 1:index + 1 + stride])
            index += 1 + stride
            cur = _unfilter(ftype, line, prev, bpp)
            if y % 8 == 0:
                for x in range(0, stride - bpp + 1, bpp * 8):
                    total += 0.2126 * cur[x] + 0.7152 * cur[x + 1] + 0.0722 * cur[x + 2]
                    count += 1
            prev = cur
        return (total / count) / 255.0 if count else None
    except (OSError, ValueError, zlib.error, struct.error):
        return None


def mean_luminance(path: str) -> float | None:
    return png_mean_luminance(path)


def add_record(theme: str, screen: str, status: str, **fields) -> None:
    entry = {
        "theme": theme,
        "screen": screen,
        "file": fields.pop("file", ""),
        "status": status,
        "captured_at_utc": datetime.now(timezone.utc).isoformat(timespec="seconds"),
    }
    entry.update(fields)
    records.append(entry)
    log(f"{theme}/{screen}: {status} {fields.get('reason', '')}".rstrip())


def capture_screen(theme: str, screen: str, marker: str, *, selected_option: str | None = None,
                   expect_theme: bool = True) -> None:
    """Verify `marker` is on screen, settle, capture, verify theme, record."""
    file_rel = os.path.join(f"MobileGamingStreamer-UI-Screenshots", theme, f"{screen}.png")
    file_path = os.path.join(OUT, file_rel)
    try:
        root = wait_stable_text()
        if not contains_marker(root, marker):
            scroll_to_top()
            root = wait_stable_text()
        if not contains_marker(root, marker):
            raise RuntimeError(f"marker {marker!r} not visible at capture time")
        selected = selected_state(root, selected_option) if selected_option else None
        _, stable = stable_capture(file_path)
        luminance = mean_luminance(file_path)
        theme_ok = None
        if expect_theme and luminance is not None:
            theme_ok = (luminance > 0.5) if theme == "Light" else (luminance < 0.5)
        theme_active = (theme_ok is True) and (selected is not False)
        if not expect_theme:
            status = "captured"
        elif theme_ok is None:
            status = "captured_theme_unverified"
        else:
            status = "captured" if theme_active else "captured_theme_mismatch"
        add_record(
            theme, screen, status, file=file_rel.replace(os.sep, "/"), marker=marker_label(marker),
            marker_visible=True, pixel_stable=stable,
            selected_option=selected_option, option_selected=selected,
            mean_luminance=None if luminance is None else round(luminance, 4),
            theme_luminance_ok=theme_ok,
        )
    except Exception as error:  # noqa: BLE001 - every failure is recorded
        try:
            save_debug_dump(f"{theme}-{screen}-failed", dump_root())
        except Exception:  # noqa: BLE001 - the dump is diagnostic only
            save_debug_dump(f"{theme}-{screen}-failed", None)
        add_record(theme, screen, "not_captured", reason=str(error), marker=marker_label(marker),
                   file=file_rel.replace(os.sep, "/"))


# --------------------------------------------------------------------------
# Overlay (run under the app's uid, overlay permission granted by workflow)
# --------------------------------------------------------------------------

def bubble_center() -> tuple[int, int]:
    """Centre of the default 48dp idle bubble (x=12dp, y=180dp), in pixels."""
    match = re.search(r"Physical density:\s*(\d+)", adb_text("shell", "wm", "density"))
    dpi = int(match.group(1)) if match else 420
    scale = dpi / 160.0
    return int(36 * scale), int(204 * scale)


def relaunch_app() -> None:
    """Force-stop removes the overlay window; relaunch returns to the app."""
    adb("shell", "am", "force-stop", PKG, timeout=60)
    time.sleep(1.5)
    adb("shell", "monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1", timeout=60)
    time.sleep(4.0)


def overlay_pass(theme: str) -> None:
    """Start the app's floating controls from its own button (Settings ->
    Advanced Settings), then capture bubble and expanded panel.

    The overlay service is not exported, so it cannot be started from adb.
    The button is the app's real entry point and reflects the permission."""
    try:
        go_settings()
        ensure_text_visible("Advanced Settings")
        tap_text("Advanced Settings")
        wait_for_marker(MARK_ADVANCED)
        wait_stable_text()
        ensure_text_visible("FLOATING CONTROLS")
        before = screencap_bytes()
        tap_text("FLOATING CONTROLS")
    except Exception as error:  # noqa: BLE001
        reason = f"could not open floating controls from the app UI: {error}"
        for name in OVERLAY:
            add_record(theme, name, "not_captured", reason=reason,
                       file=f"MobileGamingStreamer-UI-Screenshots/{theme}/{name}.png")
        return

    # Wait for the overlay to change the framebuffer. If it never does, the
    # overlay is not present in screencap output (see note in the report).
    bubble_visible = False
    deadline = time.time() + 25
    while time.time() < deadline:
        time.sleep(1.0)
        now = screencap_bytes()
        if hashlib.md5(now).hexdigest() != hashlib.md5(before).hexdigest():
            bubble_visible = True
            break
    windows = adb_text("shell", "dumpsys", "window", "windows", timeout=60)
    overlay_windows = sum(1 for line in windows.splitlines() if "type=2038" in line and PKG in line)
    run_meta[f"{theme}_overlay_windows_2038"] = overlay_windows

    bubble_path = os.path.join(OUT, "MobileGamingStreamer-UI-Screenshots", theme, "OverlayIdleBubble.png")
    bubble_bytes, bubble_stable = stable_capture(bubble_path)
    bubble_rel = f"MobileGamingStreamer-UI-Screenshots/{theme}/OverlayIdleBubble.png"
    if bubble_visible:
        add_record(theme, "OverlayIdleBubble", "captured_extra", file=bubble_rel, pixel_stable=bubble_stable,
                   note="Idle 48dp bubble only. This is NOT the requested horizontal bar.")
    else:
        add_record(theme, "OverlayIdleBubble", "captured_extra_no_overlay_pixels", file=bubble_rel,
                   pixel_stable=bubble_stable,
                   reason="Framebuffer did not change after starting the overlay; the bubble window "
                          "is not present in screencap (FLAG_SECURE windows are excluded from screenshots).")

    # Horizontal bar: the app shows it only while a broadcast is active or
    # starting. This workflow starts no broadcast, so it cannot be reached.
    add_record(theme, "OverlayCollapsed", "not_captured",
               reason="The horizontal floating bar is shown only while a broadcast is active or starting. "
                      "No broadcast is started by this workflow (no real public broadcast, and no test "
                      "double exists in the app). The idle overlay is the 48dp bubble only.",
               file=f"MobileGamingStreamer-UI-Screenshots/{theme}/OverlayCollapsed.png")

    # Expanded panel: tapping the idle bubble opens the full panel.
    before_tap = bubble_bytes
    x, y = bubble_center()
    tap_xy(x, y)
    changed = False
    deadline = time.time() + 15
    while time.time() < deadline:
        time.sleep(1.0)
        if hashlib.md5(screencap_bytes()).hexdigest() != hashlib.md5(before_tap).hexdigest():
            changed = True
            break
    exp_path = os.path.join(OUT, "MobileGamingStreamer-UI-Screenshots", theme, "OverlayExpanded.png")
    _, exp_stable = stable_capture(exp_path)
    exp_rel = f"MobileGamingStreamer-UI-Screenshots/{theme}/OverlayExpanded.png"
    if changed:
        add_record(theme, "OverlayExpanded", "captured", file=exp_rel, pixel_stable=exp_stable,
                   note="Full floating panel opened by tapping the idle bubble.")
    else:
        add_record(theme, "OverlayExpanded", "captured_no_overlay_pixels", file=exp_rel,
                   pixel_stable=exp_stable,
                   reason="Tapping the bubble produced no framebuffer change. The expanded panel is "
                          "FLAG_SECURE and is excluded from screencap, so this file does not show it.")

    relaunch_app()
    run_meta[f"{theme}_overlay_relaunched"] = True


# --------------------------------------------------------------------------
# Horizontal bar: DEBUG layout preview (no broadcast, never LIVE)
# --------------------------------------------------------------------------
#
# The real bar exists only during a real broadcast, and this workflow must not
# start one. The debug build alone carries a receiver that shows the bar as a
# layout preview: explicitly not broadcasting, no metrics, no LIVE. In that
# preview only, the window drops FLAG_SECURE so screencap can see it. The
# release metrics bar is screenshot-visible. Every record below says so.

# The service is not exported. The driver starts it as the app's own uid with
# `run-as`, which only works for the debuggable debug package.
BAR_SERVICE = f"{PKG}/com.jubersaleem.mobilegamingstreamer.overlay.FloatingControlService"
BAR_ACTION = "com.jubersaleem.mobilegamingstreamer.action.DEBUG_LAYOUT_PREVIEW"
BAR_TAG = "OverlayBar"
BAR_STATUS = "captured_layout_preview"
PNG_SIGNATURE = b"\x89PNG\r\n\x1a\n"
# Median per-channel error (0..255) allowed between the shown bar and the
# blend predicted from the hidden capture and the configured alpha.
BAR_BLEND_MEDIAN_MAX = 12.0
BAR_NOTE = ("Debug layout preview: no broadcast is running, the state is not LIVE and shows no "
            "metrics. Synthetic debug state only; the release metrics bar also allows screenshots.")


def _wh(value: str) -> tuple[int, int]:
    width, height = value.split("x", 1)
    return int(width), int(height)


def bar_clear_log() -> None:
    adb("logcat", "-c", timeout=30)


def bar_broadcast(theme: str, hide: bool = False) -> None:
    """Start the debug layout preview through run-as (debug package only).

    `am startservice` prints "Starting service" on success and "Error" or an
    exception on failure. `--user 0` is required: without it, run-as calls the
    service as user -2 (current), and the shell is refused with
    "Permission Denial ... requires INTERACT_ACROSS_USERS" (seen on the CI
    emulator, run 45585611445)."""
    args = ["shell", "run-as", PKG, "am", "startservice", "--user", "0", "-n", BAR_SERVICE,
            "-a", BAR_ACTION, "--es", "preview_theme", theme.lower()]
    if hide:
        args += ["--ez", "preview_hide", "true"]
    out = adb_text(*args, timeout=60)
    if "Starting service" not in out or "Error" in out or "Exception" in out:
        raise RuntimeError(f"debug preview start not accepted: {out.strip()[:300]}")


def bar_event(kind: str, timeout: float = 25.0) -> dict[str, str] | None:
    """Latest `OverlayBar` log line of [kind] ('measure', 'layout', 'dragged')."""
    deadline = time.time() + timeout
    while time.time() < deadline:
        out = adb_text("logcat", "-d", "-s", f"{BAR_TAG}:I", timeout=60)
        found = None
        for line in out.splitlines():
            if f"{BAR_TAG}: " not in line:
                continue
            body = line.split(f"{BAR_TAG}: ", 1)[-1]
            if body.startswith(kind + " "):
                found = body
        if found is not None:
            fields = {}
            for token in found.split():
                if "=" in token:
                    key, value = token.split("=", 1)
                    fields[key] = value
            return fields
        time.sleep(1.0)
    return None


def _png_raw(path: str):
    """(width, height, bytes-per-pixel, unfiltered rows) or None."""
    with open(path, "rb") as handle:
        data = handle.read()
    if data[:8] != PNG_SIGNATURE:
        return None
    pos, idat, header = 8, [], None
    while pos + 8 <= len(data):
        length = int.from_bytes(data[pos:pos + 4], "big")
        kind = data[pos + 4:pos + 8]
        body = data[pos + 8:pos + 8 + length]
        pos += 12 + length
        if kind == b"IHDR":
            header = struct.unpack(">IIBBBBB", body)
        elif kind == b"IDAT":
            idat.append(body)
        elif kind == b"IEND":
            break
    if header is None:
        return None
    width, height, depth, colour, _, _, interlace = header
    if depth != 8 or interlace != 0 or colour not in (2, 6):
        return None
    bpp = 3 if colour == 2 else 4
    return width, height, bpp, zlib.decompress(b"".join(idat))


def png_region_rgb(path: str, rect: tuple[int, int, int, int], step: int = 3):
    """RGB samples (every [step] pixels) inside rect=(x0, y0, x1, y1). None if unreadable."""
    try:
        decoded = _png_raw(path)
    except (OSError, ValueError, zlib.error, struct.error):
        return None
    if decoded is None:
        return None
    width, height, bpp, raw = decoded
    x0, y0, x1, y1 = rect
    x0, y0 = max(0, x0), max(0, y0)
    x1, y1 = min(width, x1), min(height, y1)
    stride = width * bpp
    prev = bytearray(stride)
    index = 0
    out = []
    for y in range(height):
        ftype = raw[index]
        line = bytearray(raw[index + 1:index + 1 + stride])
        index += 1 + stride
        cur = _unfilter(ftype, line, prev, bpp)
        if y0 <= y < y1 and (y - y0) % step == 0:
            for x in range(x0, x1, step):
                offset = x * bpp
                out.append((cur[offset], cur[offset + 1], cur[offset + 2]))
        prev = cur
    return out


def bar_blend_check(shown_path: str, hidden_path: str, rect, surface_argb: int) -> dict:
    """Is the bar translucent? Each shown pixel should equal the alpha blend of the
    bar surface over the same pixel in the bar-hidden capture. The median error must
    be small, and smaller than the error for an opaque bar (the surface colour alone)."""
    shown = png_region_rgb(shown_path, rect)
    hidden = png_region_rgb(hidden_path, rect)
    if not shown or not hidden or len(shown) != len(hidden):
        return {"verified": False, "reason": "could not decode the bar captures"}
    alpha = ((surface_argb >> 24) & 0xFF) / 255.0
    sr, sg, sb = (surface_argb >> 16) & 0xFF, (surface_argb >> 8) & 0xFF, surface_argb & 0xFF
    translucent_error, opaque_error = [], []
    for (r, g, b), (hr, hg, hb) in zip(shown, hidden):
        pr = alpha * sr + (1 - alpha) * hr
        pg = alpha * sg + (1 - alpha) * hg
        pb = alpha * sb + (1 - alpha) * hb
        translucent_error.append((abs(r - pr) + abs(g - pg) + abs(b - pb)) / 3)
        opaque_error.append((abs(r - sr) + abs(g - sg) + abs(b - sb)) / 3)
    median_t = statistics.median(translucent_error)
    median_o = statistics.median(opaque_error)
    return {
        "alpha": round(alpha, 3),
        "median_error_translucent": round(median_t, 2),
        "median_error_if_opaque": round(median_o, 2),
        "samples": len(shown),
        "verified": median_t <= BAR_BLEND_MEDIAN_MAX and median_t < median_o,
    }


def bar_preview_pass(theme: str) -> None:
    """Debug layout preview of the horizontal bar, in the current theme.

    Captures: shown (portrait), hidden, dragged, restored after a force-stop,
    reopened (hide then show), and landscape after rotation. Each measured value
    comes from the service's own OverlayBar log lines and is written to the run
    summary. Nothing is claimed beyond what the measurements show."""
    shots = os.path.join(OUT, "MobileGamingStreamer-UI-Screenshots", theme)
    os.makedirs(shots, exist_ok=True)
    checks: list[tuple[str, bool, str]] = []

    def rel(name: str) -> str:
        return f"MobileGamingStreamer-UI-Screenshots/{theme}/{name}.png"

    def capture(name: str, note: str, **fields) -> None:
        _, stable = stable_capture(os.path.join(shots, f"{name}.png"))
        add_record(theme, name, BAR_STATUS, file=rel(name), pixel_stable=stable,
                   note=f"{BAR_NOTE} {note}", **fields)

    def fail(name: str, reason: str) -> None:
        add_record(theme, name, "not_captured", reason=reason, file=rel(name))
        checks.append((name, False, reason))

    try:
        adb("shell", "settings", "put", "system", "accelerometer_rotation", "0", timeout=30)
        adb("shell", "settings", "put", "system", "user_rotation", "0", timeout=30)
        time.sleep(1.5)
        density_match = re.search(r"Physical density:\s*(\d+)", adb_text("shell", "wm", "density"))
        density = (int(density_match.group(1)) if density_match else 420) / 160.0

        # 1. Shown, portrait.
        bar_clear_log()
        bar_broadcast(theme)
        measure = bar_event("measure")
        layout = bar_event("layout")
        if measure is None:
            fail("OverlayBarPreviewShown", "no OverlayBar measurement after the debug preview broadcast")
            return
        window_w, window_h = _wh(measure["window"])
        x, y = int(measure["x"]), int(measure["y"])
        surface = int(measure["surface"], 16)
        capture("OverlayBarPreviewShown",
                f"expanded={measure['expanded']} window={window_w}x{window_h} at x={x} y={y}",
                measured=measure, layout=layout or {})
        height_ok = window_h in {round(56 * density), round(46 * density)}
        checks.append(("height matches the design (56 or 46 dp)", height_ok,
                       f"window height {window_h}px at density {density:.2f}"))
        if layout:
            checks.append(("no clipping at the window edge", layout.get("clipped") == "false",
                           f"rightEdge={layout.get('rightEdge')} limit={layout.get('limit')}"))
            checks.append(("info column not compressed below its minimum",
                           layout.get("infoCompressed") == "false",
                           f"info={layout.get('info')} infoMin={layout.get('infoMin')}"))
        else:
            checks.append(("layout reported after show", False, "no OverlayBar layout line"))

        # 2. Hidden (same content, bar removed) for the transparency check.
        bar_broadcast(theme, hide=True)
        time.sleep(2.0)
        hidden_data, _ = stable_capture(os.path.join(shots, "OverlayBarPreviewHidden.png"))
        add_record(theme, "OverlayBarPreviewHidden", BAR_STATUS, file=rel("OverlayBarPreviewHidden"),
                   note=f"{BAR_NOTE} Reference frame with the bar hidden, for the transparency check.")
        blend = bar_blend_check(
            os.path.join(shots, "OverlayBarPreviewShown.png"),
            os.path.join(shots, "OverlayBarPreviewHidden.png"),
            (x, y, x + window_w, y + window_h), surface)
        checks.append((
            "background shows through the bar (translucent)", bool(blend.get("verified")),
            f"median error translucent={blend.get('median_error_translucent')} "
            f"vs opaque={blend.get('median_error_if_opaque')} alpha={blend.get('alpha')} "
            f"samples={blend.get('samples', 0)} {blend.get('reason', '')}".strip()))

        # 3. Drag: move the bar by a known offset.
        bar_clear_log()
        bar_broadcast(theme)
        if bar_event("measure") is None:
            raise RuntimeError("bar did not reappear before the drag")
        width_px, height_px = window_w, window_h
        dx, dy = -int(width_px * 0.25), int(height_px * 3.0)
        start_x, start_y = x + width_px // 2, y + height_px // 2
        adb("shell", "input", "swipe", str(start_x), str(start_y),
            str(start_x + dx), str(start_y + dy), "600", timeout=60)
        time.sleep(1.5)
        dragged = bar_event("dragged")
        dragged_xy = (int(dragged["x"]), int(dragged["y"])) if dragged else None
        capture("OverlayBarPreviewDragged", "after a drag",
                measured=dragged or {})
        expected = (x + dx, y + dy)
        moved_ok = dragged_xy is not None and all(
            abs(a - b) <= 12 for a, b in zip(dragged_xy, expected))
        checks.append(("drag moves the bar by the gesture", moved_ok,
                       f"from ({x},{y}) expected {expected} got {dragged_xy}"))

        # 4. Restored: force-stop removes the overlay; the saved position comes back.
        adb("shell", "am", "force-stop", PKG, timeout=60)
        time.sleep(1.5)
        bar_clear_log()
        bar_broadcast(theme)
        restored = bar_event("measure")
        restored_xy = (int(restored["x"]), int(restored["y"])) if restored else None
        capture("OverlayBarPreviewRestored", "after force-stop and relaunch",
                measured=restored or {})
        checks.append(("saved position restored after a process restart",
                       restored_xy == dragged_xy and dragged_xy is not None,
                       f"dragged {dragged_xy} restored {restored_xy}"))

        # 5. Reopened: hide (minimise) then show again; position and size unchanged.
        bar_broadcast(theme, hide=True)
        time.sleep(1.0)
        bar_clear_log()
        bar_broadcast(theme)
        reopened = bar_event("measure")
        reopened_xy = (int(reopened["x"]), int(reopened["y"])) if reopened else None
        reopened_size = _wh(reopened["window"]) if reopened else None
        capture("OverlayBarPreviewReopened", "after hide and show",
                measured=reopened or {})
        checks.append(("position and size stable across hide and reopen",
                       reopened_xy == restored_xy and reopened_size == (window_w, window_h),
                       f"restored {restored_xy} reopened {reopened_xy} size {reopened_size}"))

        # 6. Landscape: rotate, the service must rebuild the bar for the new screen.
        bar_clear_log()
        adb("shell", "settings", "put", "system", "user_rotation", "1", timeout=30)
        time.sleep(3.0)
        landscape = bar_event("measure", timeout=30)
        landscape_layout = bar_event("layout", timeout=30)
        capture("OverlayBarPreviewLandscape", "after rotating to landscape",
                measured=landscape or {}, layout=landscape_layout or {})
        if landscape is None:
            checks.append(("bar rebuilt for landscape", False, "no new measurement after rotation"))
        else:
            land_w, land_h = _wh(landscape["window"])
            screen_w, screen_h = _wh(landscape["screen"])
            checks.append(("bar rebuilt for landscape", screen_w > screen_h,
                           f"screen={screen_w}x{screen_h} window={land_w}x{land_h}"))
            if landscape_layout:
                checks.append(("no clipping in landscape", landscape_layout.get("clipped") == "false",
                               f"rightEdge={landscape_layout.get('rightEdge')} limit={landscape_layout.get('limit')}"))
    except Exception as error:  # noqa: BLE001
        add_record(theme, "OverlayBarPreview", "not_captured",
                   reason=f"bar layout preview failed: {error}",
                   file=f"MobileGamingStreamer-UI-Screenshots/{theme}/OverlayBarPreviewShown.png")
        checks.append(("bar preview pass completed", False, str(error)))
    finally:
        try:
            adb("shell", "settings", "put", "system", "user_rotation", "0", timeout=30)
            adb("shell", "settings", "put", "system", "accelerometer_rotation", "1", timeout=30)
        except Exception:  # noqa: BLE001
            pass
        relaunch_app()
        run_meta[f"{theme}_bar_preview_checks"] = [
            {"check": name, "passed": ok, "detail": detail} for name, ok, detail in checks]
        for name, ok, detail in checks:
            annotate("notice" if ok else "warning", f"{theme} bar preview: {'PASS' if ok else 'FAIL'}",
                     f"{name} -- {detail}")


# --------------------------------------------------------------------------
# Passes
# --------------------------------------------------------------------------

def select_theme(theme: str, option: str) -> None:
    """Settings -> Appearance -> option. The change is made in the app UI."""
    go_settings()
    ensure_text_visible("Appearance")
    tap_text("Appearance")
    wait_for_marker(MARK_APPEARANCE)
    tap_text(option)
    deadline = time.time() + 15
    while time.time() < deadline:
        if selected_state(dump_root(), option):
            break
        time.sleep(0.6)
    capture_screen(theme, "Appearance", MARK_APPEARANCE, selected_option=option)
    back_to(MARK_SETTINGS)


def settings_row(theme: str, row_label: str, screen: str, marker: str) -> None:
    try:
        go_settings()
        ensure_text_visible(row_label)
        tap_text(row_label)
        wait_for_marker(marker)
    except Exception as error:  # noqa: BLE001
        add_record(theme, screen, "not_captured", reason=f"navigation failed: {error}",
                   marker=marker_label(marker), file=f"MobileGamingStreamer-UI-Screenshots/{theme}/{screen}.png")
        return
    capture_screen(theme, screen, marker)
    back_to(MARK_SETTINGS)


def nav_screen(theme: str, label: str, screen: str, marker: str) -> None:
    try:
        tap_text(label, dock=True)
        wait_for_marker(marker)
    except Exception as error:  # noqa: BLE001
        add_record(theme, screen, "not_captured", reason=f"navigation failed: {error}",
                   marker=marker_label(marker), file=f"MobileGamingStreamer-UI-Screenshots/{theme}/{screen}.png")
        return
    capture_screen(theme, screen, marker)


def run_theme(theme: str, option: str) -> None:
    log(f"=== {theme} pass ===")
    try:
        select_theme(theme, option)
    except Exception as error:  # noqa: BLE001
        log(f"theme selection failed: {error}")
        add_record(theme, "Appearance", "not_captured", reason=f"theme selection failed: {error}",
                   file=f"MobileGamingStreamer-UI-Screenshots/{theme}/Appearance.png")
    try:
        go_settings()
        capture_screen(theme, "Settings", MARK_SETTINGS)
    except Exception as error:  # noqa: BLE001
        add_record(theme, "Settings", "not_captured", reason=str(error),
                   file=f"MobileGamingStreamer-UI-Screenshots/{theme}/Settings.png")
    settings_row(theme, "Accounts & Integrations", "Accounts", MARK_ACCOUNTS)
    settings_row(theme, "Output Layout", "OutputLayout", MARK_OUTPUT)
    settings_row(theme, "Metadata / Broadcast Manager", "BroadcastManager", MARK_BROADCAST)
    settings_row(theme, "Advanced Settings", "Advanced", MARK_ADVANCED)
    settings_row(theme, "Stream Diagnostics", "Diagnostics", MARK_DIAGNOSTICS)
    try:
        go_settings()
    except Exception:  # noqa: BLE001
        pass
    nav_screen(theme, "Stream", "Stream", MARK_STREAM)
    nav_screen(theme, "Scenes", "Scenes", MARK_SCENES)
    nav_screen(theme, "Audio", "Audio", MARK_AUDIO)
    try:
        overlay_pass(theme)
    except Exception as error:  # noqa: BLE001
        for name in OVERLAY:
            add_record(theme, name, "not_captured", reason=f"overlay step failed: {error}",
                       file=f"MobileGamingStreamer-UI-Screenshots/{theme}/{name}.png")
    bar_preview_pass(theme)


# --------------------------------------------------------------------------
# Metadata & manifest
# --------------------------------------------------------------------------

def collect_run_metadata() -> None:
    def prop(name: str) -> str:
        return adb_text("shell", "getprop", name).strip()

    package_dump = adb_text("shell", "dumpsys", "package", PKG, timeout=60)
    version_name = re.search(r"versionName=(\S+)", package_dump)
    version_code = re.search(r"versionCode=(\d+)", package_dump)
    avd_cfg = os.path.expanduser("~/.android/avd/test_avd.avd/config.ini")
    avd = {}
    if os.path.exists(avd_cfg):
        with open(avd_cfg, encoding="utf-8", errors="replace") as fh:
            for line in fh:
                if "=" in line and any(k in line for k in ("hw.lcd", "image.sysdir", "avd.ini.displayname", "hw.gpu", "abi.type")):
                    key, _, value = line.strip().partition("=")
                    avd[key] = value
    run_meta.update({
        "package": PKG,
        "version_name": version_name.group(1) if version_name else "unknown",
        "version_code": version_code.group(1) if version_code else "unknown",
        "source_commit": os.environ.get("GITHUB_SHA", "unknown"),
        "source_branch": os.environ.get("GITHUB_REF_NAME", "unknown"),
        "apk_sha256": os.environ.get("APK_SHA256", "unknown"),
        "android_release": prop("ro.build.version.release"),
        "android_sdk": prop("ro.build.version.sdk"),
        "device_model": prop("ro.product.model"),
        "wm_size": adb_text("shell", "wm", "size").strip(),
        "wm_density": adb_text("shell", "wm", "density").strip(),
        "avd_config": avd,
        "captured_at_utc": datetime.now(timezone.utc).isoformat(timespec="seconds"),
    })


def write_manifest() -> None:
    seen = {(r["theme"], r["screen"]) for r in records}
    for theme in ("Dark", "Light"):
        for screen in REQUIRED + OVERLAY:
            if (theme, screen) not in seen:
                records.append({"theme": theme, "screen": screen, "status": "not_attempted",
                                "reason": "pass aborted before this screen", "file": ""})
    doc = {"run": run_meta, "entries": records}
    with open(os.path.join(OUT, "manifest.json"), "w", encoding="utf-8") as fh:
        json.dump(doc, fh, indent=2, ensure_ascii=False)
    lines = [
        "# UI visual QA manifest", "",
        f"Source commit: `{run_meta.get('source_commit')}`  ",
        f"App: `{run_meta.get('package')}` version `{run_meta.get('version_name')}` (code `{run_meta.get('version_code')}`)  ",
        f"APK SHA-256: `{run_meta.get('apk_sha256')}`  ",
        f"Emulator: {run_meta.get('device_model')}, Android {run_meta.get('android_release')} (SDK {run_meta.get('android_sdk')}), {run_meta.get('wm_size')}, {run_meta.get('wm_density')}", "",
        "| Theme | Screen | Status | Theme check | Marker | File | Reason |",
        "|---|---|---|---|---|---|---|",
    ]
    for r in records:
        theme_check = "-"
        if r.get("mean_luminance") is not None:
            theme_check = f"lum {r['mean_luminance']} ({'ok' if r.get('theme_luminance_ok') else 'MISMATCH'})"
        lines.append("| {t} | {s} | {st} | {tc} | {m} | {f} | {rs} |".format(
            t=r["theme"], s=r["screen"], st=r["status"], tc=theme_check,
            m=(r.get("marker") or "-").replace("|", "/"), f=r.get("file") or "-",
            rs=(r.get("reason") or r.get("note") or "").replace("|", "/")))
    with open(os.path.join(OUT, "manifest.md"), "w", encoding="utf-8") as fh:
        fh.write("\n".join(lines) + "\n")


def summarize_for_annotations() -> None:
    """Put the outcome in the run's annotations (readable without the job log)."""
    counts: dict[str, int] = {}
    for r in records:
        counts[r["status"]] = counts.get(r["status"], 0) + 1
    annotate("notice", "UI QA status", "; ".join(f"{k}={v}" for k, v in sorted(counts.items())))
    captured = [
        f"{r['theme']}/{r['screen']} lum={r.get('mean_luminance')} sel={r.get('option_selected')}"
        for r in records if r["status"] in ("captured", "captured_extra")
    ]
    annotate("notice", "captured screens", "; ".join(captured) or "none")
    for r in records:
        if r["status"] in ("captured", "captured_extra", "captured_extra_no_overlay_pixels",
                           "captured_no_overlay_pixels", BAR_STATUS):
            continue
        detail = r.get("reason") or (
            f"mean_luminance={r.get('mean_luminance')} option_selected={r.get('option_selected')} "
            f"option={r.get('selected_option')} theme_luminance_ok={r.get('theme_luminance_ok')}")
        annotate("warning", f"{r['theme']} {r['screen']}", f"{r['status']}: {detail}")
    if failure_sample:
        annotate("error", "first failure - on screen", failure_sample[0])


def required_ok() -> bool:
    for theme in ("Dark", "Light"):
        for screen in REQUIRED:
            match = [r for r in records if r["theme"] == theme and r["screen"] == screen]
            if not match or match[-1]["status"] != "captured":
                return False
    return True


def main() -> int:
    os.makedirs(SHOTS, exist_ok=True)
    os.makedirs(DEBUG, exist_ok=True)
    try:
        wait_for_marker(MARK_STREAM, timeout=120)
    except Exception as error:  # noqa: BLE001
        log(f"app did not reach the Stream screen: {error}")
    # Test setup only: allow the overlay (permission flow is not exercised here).
    adb("shell", "appops", "set", PKG, "SYSTEM_ALERT_WINDOW", "allow", timeout=30)
    aborted = None
    try:
        run_theme("Dark", "DARK")
        run_theme("Light", "LIGHT")
    except Exception as error:  # noqa: BLE001 - reported below, outputs still written
        aborted = f"{type(error).__name__}: {error}"
        log(f"run aborted: {aborted}")
        annotate("error", "UI QA aborted", aborted)
    finally:
        # Always leave the outcome in the annotations and the manifest.
        collect_run_metadata()
        summarize_for_annotations()
        logcat = adb_text("logcat", "-d", "-v", "time", timeout=120)
        with open(os.path.join(DEBUG, "logcat-end.txt"), "w", encoding="utf-8") as fh:
            fh.write(logcat)
        crashes = [line for line in logcat.splitlines() if f"Process: {PKG}," in line]
        run_meta["fatal_exceptions_in_logcat"] = len(crashes)
        run_meta["aborted"] = aborted
        write_manifest()
    ok = aborted is None and required_ok() and not crashes
    log(f"required screens captured: {ok}; fatal exceptions: {len(crashes)}")
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
