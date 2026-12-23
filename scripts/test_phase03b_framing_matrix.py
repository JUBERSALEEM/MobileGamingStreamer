#!/usr/bin/env python3
"""Phase 03B follow-up — deterministic framing, crop, rotation and viewport matrix.

Executable local harness mirroring the exact Kotlin formulas in
OutputTransform.kt, DualOutputEngine.drawPipeline(), OutputGlProgram.draw(),
CaptureTextureTransform.compose(), DirectSceneGlRenderer/DirectSceneBlur,
SpsColorPatcher.java and StreamConnectionPolicy.kt, plus source-signature
assertions that the production files still implement those formulas.

It proves mathematical/reproduction consistency, NOT device or receiver output.
"""
import math
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
OUT_TRANSFORM = ROOT / "app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/OutputTransform.kt"
OUT_GL = ROOT / "app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/OutputGlProgram.kt"
DUAL = ROOT / "app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DualOutputEngine.kt"
CAPTURE_XFORM = ROOT / "app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/CaptureTextureTransform.kt"
DIRECT = ROOT / "app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DirectSceneGlRenderer.kt"
PIPELINE = ROOT / "app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/OutputPipeline.kt"
SERVICE = ROOT / "app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt"
SPS = ROOT / "rootencoder-encoder/src/main/java/com/pedro/encoder/utils/SpsColorPatcher.java"
DISPLAY = ROOT / "rootencoder-library/src/main/java/com/pedro/library/base/DisplayBase.java"
VIDEO_ENCODER = ROOT / "rootencoder-encoder/src/main/java/com/pedro/encoder/video/VideoEncoder.java"
REPORT = ROOT / "app/src/main/java/com/jubersaleem/mobilegamingstreamer/diagnostics/DiagnosticsReport.kt"
RECORDING = ROOT / "app/src/main/java/com/jubersaleem/mobilegamingstreamer/diagnostics/PipelineRecording.kt"


class Rect:
    def __init__(self, left, top, width, height):
        self.left, self.top, self.width, self.height = left, top, width, height

    @property
    def right(self):
        return self.left + self.width

    @property
    def bottom(self):
        return self.top + self.height

    def __eq__(self, other):
        return isinstance(other, Rect) and (self.left, self.top, self.width, self.height) == (
            other.left, other.top, other.width, other.height)

    def __repr__(self):
        return f"Rect({self.left},{self.top},{self.width},{self.height})"


ZERO = Rect(0, 0, 0, 0)


def edge_round(value):
    """Kotlin OutputTransform.edgeRound: half-up (floor(x + 0.5))."""
    return math.floor(value + 0.5)


def clamp(value, lo, hi):
    return min(max(value, lo), hi)


def map_rotated_crop_to_source(left_rot, top_rot, width_rot, height_rot, sw, sh, rotation):
    """Exact mirror of OutputTransform.mapRotatedCropToSource.finish."""
    w, h = float(sw), float(sh)

    def finish(l, t, ww, hh):
        left = clamp(edge_round(l), 0, max(0, sw - 1))
        top = clamp(edge_round(t), 0, max(0, sh - 1))
        right = clamp(edge_round(l + ww), left + 1, sw)
        bottom = clamp(edge_round(t + hh), top + 1, sh)
        return Rect(left, top, right - left, bottom - top)

    if rotation == 90:
        return finish(sw - (top_rot + height_rot), left_rot, height_rot, width_rot)
    if rotation == 180:
        return finish(w - (left_rot + width_rot), h - (top_rot + height_rot), width_rot, height_rot)
    if rotation == 270:
        return finish(top_rot, sh - (left_rot + width_rot), height_rot, width_rot)
    return finish(left_rot, top_rot, width_rot, height_rot)


def resolve(sw, sh, ow, oh, scaling, rotation=0, pan=0, tilt=0):
    """Exact mirror of OutputTransform.resolve (returns dict of rectangles)."""
    assert sw > 0 and sh > 0 and ow > 0 and oh > 0 and ow <= 8192 and oh <= 8192
    assert rotation in (0, 90, 180, 270)
    assert -100 <= pan <= 100 and -100 <= tilt <= 100
    quarter = rotation in (90, 270)
    src_w = sh if quarter else sw
    src_h = sw if quarter else sh
    out_w, out_h = float(ow), float(oh)
    contain = min(out_w / src_w, out_h / src_h)
    cover = max(out_w / src_w, out_h / src_h)
    scale = contain if scaling == "FIT" else cover
    painted_w, painted_h = src_w * scale, src_h * scale
    dest_w = painted_w if scaling == "FIT" else out_w
    dest_h = painted_h if scaling == "FIT" else out_h
    visible_w, visible_h = dest_w / scale, dest_h / scale
    overflow_x = max(src_w - visible_w, 0.0)
    overflow_y = max(src_h - visible_h, 0.0)
    pan_f, tilt_f = pan / 100.0, tilt / 100.0
    crop_left = clamp(overflow_x / 2.0 + (overflow_x / 2.0) * pan_f, 0.0, overflow_x)
    crop_top = clamp(overflow_y / 2.0 + (overflow_y / 2.0) * tilt_f, 0.0, overflow_y)
    source_crop = map_rotated_crop_to_source(crop_left, crop_top, visible_w, visible_h, sw, sh, rotation)
    dest_left_d = (out_w - dest_w) / 2.0 if scaling == "FIT" else 0.0
    dest_top_d = (out_h - dest_h) / 2.0 if scaling == "FIT" else 0.0
    left = edge_round(dest_left_d)
    top = edge_round(dest_top_d)
    destination = Rect(left, top,
                       clamp(edge_round(dest_left_d + dest_w) - left, 0, ow - left),
                       clamp(edge_round(dest_top_d + dest_h) - top, 0, oh - top))
    if destination.width <= 0 or destination.height <= 0:
        fill = Rect(0, 0, ow, oh)
    elif destination.height < oh:
        fill = Rect(0, 0, ow, destination.top)
    elif destination.width < ow:
        fill = Rect(0, 0, destination.left, oh)
    else:
        fill = ZERO
    return dict(source_crop=source_crop, destination=destination, fill=fill, scale=scale,
                rotated_crop=(crop_left, crop_top, visible_w, visible_h),
                rotated_extents=(src_w, src_h), ow=ow, oh=oh, rotation=rotation, scaling=scaling)


def bottom_left_viewport(ow, oh, dest):
    assert 0 <= dest.left and 0 <= dest.top and dest.width >= 0 and dest.height >= 0
    assert dest.left + dest.width <= ow and dest.top + dest.height <= oh
    return Rect(dest.left, oh - dest.top - dest.height, dest.width, dest.height)


def gl_uv_from_crop(crop, sw, sh):
    """Exact mirror of DualOutputEngine.drawPipeline() V-flipped UV inputs."""
    u0 = clamp(crop.left / float(sw), 0.0, 1.0)
    u1 = clamp(crop.right / float(sw), 0.0, 1.0)
    v0 = clamp(1.0 - crop.bottom / float(sh), 0.0, 1.0)
    v1 = clamp(1.0 - crop.top / float(sh), 0.0, 1.0)
    return u0, v0, u1, v1


def compose_st(producer, u, v, w, h):
    """Exact mirror of CaptureTextureTransform.compose (column-major)."""
    out = [0.0] * 16
    for row in range(4):
        out[row] = producer[row] * w
        out[4 + row] = producer[4 + row] * h
        out[8 + row] = producer[8 + row]
        out[12 + row] = producer[row] * u + producer[4 + row] * v + producer[12 + row]
    return out


def identity():
    return [1.0, 0, 0, 0, 0, 1.0, 0, 0, 0, 0, 1.0, 0, 0, 0, 0, 1.0]


def st_apply(st, s, t):
    return (st[0] * s + st[4] * t + st[12], st[1] * s + st[5] * t + st[13])


def rotated_crop_from_source(source_crop, sw, sh, rotation):
    """Inverse of mapRotatedCropToSource: express the real source crop in rotated space."""
    if rotation == 0:
        return (source_crop.left, source_crop.top, source_crop.width, source_crop.height)
    if rotation == 90:
        # rot x = src y ; rot y = W - src x
        l = source_crop.top
        t = sw - source_crop.right
        return (l, t, source_crop.height, source_crop.width)
    if rotation == 180:
        return (sw - source_crop.right, sh - source_crop.bottom,
                source_crop.width, source_crop.height)
    # 270: rot x = H - src y ; rot y = src x
    return (sh - source_crop.bottom, source_crop.left,
            source_crop.height, source_crop.width)


MATRIX = [
    # (sourceW, sourceH, outW, outH)
    (1920, 1080, 1920, 1080),
    (1920, 1080, 1080, 1920),
    (1080, 1920, 1920, 1080),
    (1440, 2560, 1080, 1920),
    (2560, 1440, 1080, 1920),
    (1080, 1920, 1080, 1920),
    (1280, 720, 1280, 720),
    (1280, 720, 1080, 1920),
    (2560, 1440, 2560, 1440),
    (2560, 1440, 1080, 1081),
    (1080, 1080, 1080, 1081),
    (1080, 1920, 1079, 1919),
    (1440, 3120, 1080, 1920),
    (1920, 1080, 720, 1280),
]


class FramingMatrixTest(unittest.TestCase):
    def check_invariants(self, sw, sh, ow, oh, scaling, rotation, pan, tilt):
        p = resolve(sw, sh, ow, oh, scaling, rotation, pan, tilt)
        crop, dest, fill = p["source_crop"], p["destination"], p["fill"]

        # Source crop bounds.
        self.assertGreaterEqual(crop.left, 0)
        self.assertGreaterEqual(crop.top, 0)
        self.assertLessEqual(crop.right, sw)
        self.assertLessEqual(crop.bottom, sh)
        self.assertGreater(crop.width, 0)
        self.assertGreater(crop.height, 0)

        # Destination bounds and GL bottom-left conversion.
        self.assertGreaterEqual(dest.left, 0)
        self.assertGreaterEqual(dest.top, 0)
        self.assertLessEqual(dest.right, ow)
        self.assertLessEqual(dest.bottom, oh)
        gl = bottom_left_viewport(ow, oh, dest)
        self.assertEqual(gl.left, dest.left)
        self.assertEqual(gl.width, dest.width)
        self.assertEqual(gl.height, dest.height)
        self.assertEqual(dest.top, oh - (gl.top + gl.height))  # no 1px shift/seam

        # Full coverage / symmetric bars contract.
        if scaling == "FIT":
            self.assertLessEqual(dest.width, ow)
            self.assertLessEqual(dest.height, oh)
            self.assertEqual(dest.left, (ow - dest.width) // 2 if (ow - dest.width) % 2 == 0
                             else math.floor((ow - dest.width) / 2.0 + 0.5))
            if dest.height < oh:
                # fillBand reports the per-side inset (top band); an odd
                # remainder may leave a 1px difference between top and bottom.
                self.assertEqual(dest.top, fill.height)
                self.assertLessEqual(abs(oh - (dest.height + 2 * fill.height)), 1)
            elif dest.width < ow:
                self.assertEqual(dest.left, fill.width)
                self.assertLessEqual(abs(ow - (dest.width + 2 * fill.width)), 1)
            else:
                self.assertEqual(ZERO, fill)
            # Complete source visible (within 1px rounding).
            rot_w, rot_h = p["rotated_extents"]
            self.assertLessEqual(abs(p["rotated_crop"][2] - rot_w), 1.0)
            self.assertLessEqual(abs(p["rotated_crop"][3] - rot_h), 1.0)
        else:
            self.assertEqual(Rect(0, 0, ow, oh), dest)
            self.assertEqual(ZERO, fill)
            # Pan/tilt ±100 must land on frame edges, never past them.
            if pan == 100 and p["rotated_extents"][0] > p["rotated_crop"][2] + 1:
                self.assertLessEqual(p["rotated_crop"][0] + p["rotated_crop"][2], p["rotated_extents"][0])
            if tilt == 100 and p["rotated_extents"][1] > p["rotated_crop"][3] + 1:
                self.assertLessEqual(p["rotated_crop"][1] + p["rotated_crop"][3], p["rotated_extents"][1])

        # Aspect preservation: sampled source region aspect ≈ destination aspect.
        # In rotated space the sampled window is rotated_crop (before mapping to source).
        rc_l, rc_t, rc_w, rc_h = p["rotated_crop"]
        src_ar = rc_w / rc_h
        dst_ar = dest.width / dest.height
        self.assertLess(abs(src_ar - dst_ar) / max(src_ar, dst_ar), 0.02,
                        f"stretch: {sw}x{sh}->{ow}x{oh} {scaling} rot={rotation} pan={pan} tilt={tilt}")

        # Rotation maps crop back to original source consistently (no double swap).
        rot_crop = rotated_crop_from_source(crop, sw, sh, rotation)
        self.assertLessEqual(abs(rot_crop[0] - rc_l), 1.5)
        self.assertLessEqual(abs(rot_crop[1] - rc_t), 1.5)
        self.assertLessEqual(abs(rot_crop[2] - rc_w), 1.5)
        self.assertLessEqual(abs(rot_crop[3] - rc_h), 1.5)

        # DualOutputEngine UV conversion + OutputGlProgram ST composition agree.
        u0, v0, u1, v1 = gl_uv_from_crop(crop, sw, sh)
        self.assertLessEqual(v0, v1)
        self.assertLessEqual(u0, u1)
        st = compose_st(identity(), u0, v0, u1 - u0, v1 - v0)
        uv_bl, uv_tl = st_apply(st, 0.0, 0.0), st_apply(st, 0.0, 1.0)
        uv_br, uv_tr = st_apply(st, 1.0, 0.0), st_apply(st, 1.0, 1.0)
        # Bottom-left UV → top-left crop pixel coordinates.
        self.assertAlmostEqual(uv_bl[0] * sw, crop.left, places=2)
        self.assertAlmostEqual((1.0 - uv_bl[1]) * sh, crop.bottom, places=2)
        self.assertAlmostEqual(uv_tr[0] * sw, crop.right, places=2)
        self.assertAlmostEqual((1.0 - uv_tr[1]) * sh, crop.top, places=2)
        self.assertAlmostEqual(uv_tl[0], uv_bl[0], places=6)
        self.assertAlmostEqual(uv_br[1], uv_bl[1], places=6)
        return p

    def test_required_resolution_matrix_all_modes(self):
        count = 0
        for (sw, sh, ow, oh) in MATRIX:
            for mode in ("FIT", "FILL", "CROP"):
                self.check_invariants(sw, sh, ow, oh, mode, 0, 0, 0)
                count += 1
        self.assertEqual(len(MATRIX) * 3, count)

    def test_all_four_rotations_and_pan_tilt_boundaries(self):
        count = 0
        for (sw, sh, ow, oh) in MATRIX[:10]:
            for rotation in (0, 90, 180, 270):
                for mode in ("FIT", "FILL", "CROP"):
                    for pan, tilt in ((-100, -100), (0, 0), (100, 100), (100, -100)):
                        self.check_invariants(sw, sh, ow, oh, mode, rotation, pan, tilt)
                        count += 1
        self.assertEqual(10 * 4 * 3 * 4, count)

    def test_symmetric_letterbox_and_odd_one_pixel_case(self):
        p = self.check_invariants(1080, 1080, 1080, 1081, "FIT", 0, 0, 0)
        self.assertEqual(Rect(0, 1, 1080, 1080), p["destination"])
        self.assertEqual(0, bottom_left_viewport(1080, 1081, p["destination"]).top)
        p2 = self.check_invariants(1920, 1080, 1080, 1920, "FIT", 0, 0, 0)
        self.assertEqual(656, p2["destination"].top)
        self.assertEqual(608, p2["destination"].height)
        self.assertEqual(656, bottom_left_viewport(1080, 1920, p2["destination"]).top)

    def test_simultaneous_destinations_with_different_aspects(self):
        sources = [(1920, 1080), (1080, 1920), (1440, 2560)]
        dests = [(1920, 1080), (1080, 1920), (2560, 1440), (1079, 1919)]
        for sw, sh in sources:
            placements = []
            for ow, oh in dests:
                for mode in ("FIT", "FILL", "CROP"):
                    placements.append(self.check_invariants(sw, sh, ow, oh, mode, 0, 0, 0))
            self.assertEqual(len(dests) * 3, len(placements))
            # Each destination is independent: no cross-destination mutation.
            self.assertEqual(placements[0]["destination"],
                             self.check_invariants(sw, sh, *dests[0], "FIT", 0, 0, 0)["destination"])


class ProductionSourceContractTest(unittest.TestCase):
    """Guards that the executable math mirrors the actual production code."""

    def test_production_geometry_and_viewport_formulas_unchanged(self):
        t = OUT_TRANSFORM.read_text()
        self.assertIn("kotlin.math.floor(value + 0.5).toInt()", t)
        self.assertIn("top = outputHeight - destination.top - destination.height", t)
        self.assertIn("90 -> finish(", t)
        self.assertIn("270 -> finish(", t)
        self.assertIn("val contain = minOf(outW / srcW, outH / srcH)", t)
        self.assertIn("val cover = maxOf(outW / srcW, outH / srcH)", t)
        gl = OUT_GL.read_text()
        self.assertIn("OutputTransform.bottomLeftViewport(", gl)
        self.assertIn("CaptureTextureTransform.compose(", gl)
        dual = DUAL.read_text()
        self.assertIn("val v0 = (1f - crop.bottom / sh).coerceIn(0f, 1f)", dual)
        self.assertIn("val v1 = (1f - crop.top / sh).coerceIn(0f, 1f)", dual)
        xform = CAPTURE_XFORM.read_text()
        self.assertIn("out[12 + row] = producer[row] * u + producer[4 + row] * v + producer[12 + row]", xform)

    def test_foreground_blur_isolation_and_highp_precision_preserved(self):
        direct = DIRECT.read_text()
        self.assertIn("#ifdef GL_FRAGMENT_PRECISION_HIGH", direct)
        self.assertIn("DirectSceneBlur.stepUv(radiusPx, cover.width)", direct)
        self.assertIn("DirectSceneBlur.stepUv(radiusPx, height.toFloat())", direct)
        # Foreground layers are drawn with zero blur step; only the background quad sets stepUV.
        self.assertIn("if (stepUV.x != 0.0 || stepUV.y != 0.0)", direct)
        self.assertIn("rotation = planned.rotation, centreX = planned.centreX, centreY = planned.centreY", direct)
        self.assertNotIn("ImageReader(", direct)
        self.assertNotIn("Bitmap.createBitmap", direct.split("private fun background")[0])

    def test_sps_patcher_and_recording_streaming_colour_parity(self):
        src = SPS.read_text()
        self.assertIn("patchMediaFormatColorToBt709", src)
        self.assertIn("video_signal_type_present_flag", src)
        self.assertIn("colour_description_present_flag", src)
        # Bit reader parses before any byte write; malformed SPS returns original bytes.
        self.assertLess(src.index("int profile_idc"), src.index("br.writeBits(1, 8)"))
        self.assertIn("catch (Exception e)", src)
        self.assertIn("isBt709Forced()", VIDEO_ENCODER.read_text())
        self.assertIn("new SpsColorPatcher().patchMediaFormatColorToBt709(mediaFormat)", DISPLAY.read_text())
        self.assertIn("forceBt709Color(true)", SERVICE.read_text())
        self.assertIn("patchSpsNalColorToBt709(", PIPELINE.read_text())

    def test_cbr_api_level_and_recovery_budget_alignment(self):
        p = PIPELINE.read_text()
        self.assertIn("android.os.Build.VERSION_CODES.LOLLIPOP", p)
        self.assertIn("CodecUtil.isCBRModeSupported(codecInfo, MediaFormat.MIMETYPE_VIDEO_AVC)", p)
        s = SERVICE.read_text()
        self.assertIn("socket_write_silence", s)
        self.assertIn("setPrimaryReTries(remaining)", s)
        self.assertIn("MAX_ATTEMPTS - recoveryDriver.state.attemptsUsed + 1", s)

    def test_diagnostic_report_honesty_and_redaction_contracts(self):
        r = REPORT.read_text()
        rec = RECORDING.read_text()
        self.assertIn("const val NOT_AVAILABLE = \"NOT AVAILABLE\"", r)
        self.assertIn("sanitizeDiagnosticText", r)
        self.assertIn("local render/encoder FPS are NOT receiver playback FPS", r)
        self.assertIn("configured (requested) ≠ encoded (compressed codec output) ≠ delivered", r)
        self.assertIn("frameSizeMismatch", r)
        self.assertIn("textReport()", rec)
        self.assertIn('"abi"', rec)


if __name__ == "__main__":
    unittest.main(verbosity=2)
