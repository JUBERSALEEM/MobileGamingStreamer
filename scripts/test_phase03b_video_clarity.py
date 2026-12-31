#!/usr/bin/env python3
"""Phase 03B: executable audit of video clarity/continuity defects and fixes.

These are deterministic, pure-Python reproductions of the exact production
decisions (AVC access-unit filtering, separable blur UV steps, shader precision,
encoder colour/rate configuration, silent-socket recovery routing). They
demonstrate the baseline failures and the fixed behaviour without an Android
SDK, device, or receiver. They are NOT device or receiver verification.
"""
from pathlib import Path
import math
import struct
import unittest

ROOT = Path(__file__).resolve().parents[1]
APP = ROOT / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer'
CAP = APP / 'capture'
RTMP = ROOT / 'rtmp-transport/src/main/java/com/pedro/rtmp'
ENC = ROOT / 'rootencoder-encoder/src/main'

H264_PACKET = RTMP / 'flv/video/packet/H264Packet.kt'
DIRECT_RENDERER = CAP / 'DirectSceneGlRenderer.kt'
OUTPUT_GL_PROGRAM = CAP / 'OutputGlProgram.kt'
SDR_FILTER = CAP / 'EnhancedSdrFilterRender.kt'
CAMERA_GLSL = ENC / 'res/raw/camera_fragment.glsl'
SIMPLE_GLSL = ENC / 'res/raw/simple_fragment.glsl'
OUTPUT_PIPELINE = CAP / 'OutputPipeline.kt'
SERVICE = CAP / 'RtmpBroadcastService.kt'
POLICY = CAP / 'StreamConnectionPolicy.kt'


def annex_b(*nals):
    """Build an Annex-B access unit from NAL payloads (first byte = header)."""
    return b''.join(b'\x00\x00\x00\x01' + nal for nal in nals)


def extract_nals(data):
    """Mirror NalReader.extractNals(..., removeStartCode=true) for AVC Annex-B."""
    data = bytearray(data)
    starts = []
    i = 0
    while i + 3 < len(data):
        if data[i] == 0 and data[i + 1] == 0 and data[i + 2] == 1:
            starts.append((i, i + 3))
            i += 3
        elif data[i] == 0 and data[i + 1] == 0 and data[i + 2] == 0 and data[i + 3] == 1:
            starts.append((i, i + 4))
            i += 4
        else:
            i += 1
    out = []
    for idx, (_, payload) in enumerate(starts):
        end = starts[idx + 1][0] if idx + 1 < len(starts) else len(data)
        payload_bytes = bytes(data[payload:end])
        if payload_bytes:
            out.append(payload_bytes)
    return out


def baseline_tag(nals, is_keyframe):
    """Exact pre-03B H264Packet.createFlvPacket NALU tag/return logic."""
    if not nals:
        return None
    kind = nals[0][0] & 0x1F
    if kind == 5 or is_keyframe:
        return (0x17, nals)
    if kind in (7, 8):
        return None  # early return dropped the whole access unit
    return (0x27, nals)


def fixed_decision(nals, is_keyframe):
    """Post-03B H264Packet.createFlvPacket NALU decision (sequence header omitted)."""
    picture = [n for n in nals if (n[0] & 0x1F) not in (7, 8)]
    if not picture:
        return None
    has_idr = is_keyframe or any((n[0] & 0x1F) == 5 for n in picture)
    return (0x17 if has_idr else 0x27, picture)


def flv_nalu_bytes(tag, nals):
    """AVCC length-prefixed FLV video payload for the emitted NALs."""
    out = bytearray([tag, 0x01, 0, 0, 0])
    for nal in nals:
        out += struct.pack('>I', len(nal)) + nal
    return bytes(out)


class Phase03BH264AccessUnitTest(unittest.TestCase):
    def test_inband_sps_pps_plus_idr_used_to_drop_the_entire_idr(self):
        sps = bytes([0x67, 0x42, 0xC0, 0x1E])
        pps = bytes([0x68, 0xCE, 0x38, 0x80])
        idr = bytes([0x65, 0x88, 0x84, 0x21])
        nals = extract_nals(annex_b(sps, pps, idr))
        self.assertEqual(3, len(nals))
        # Baseline: first NAL is SPS, so the IDR in the same access unit vanished.
        self.assertIsNone(baseline_tag(nals, is_keyframe=False))
        tag, picture = fixed_decision(nals, is_keyframe=False)
        self.assertEqual(0x17, tag)
        self.assertEqual([idr], picture)
        self.assertEqual([0x17, 0x01, 0, 0, 0, 0, 0, 0, 4] + list(idr),
                         list(flv_nalu_bytes(tag, picture)))

    def test_leading_sei_or_aud_plus_idr_used_to_be_tagged_inter_frame(self):
        for prefix in (bytes([0x09, 0x10]), bytes([0x06, 0x05, 0xAB])):
            idr = bytes([0x65, 0xAA, 0xBB])
            nals = extract_nals(annex_b(prefix, idr))
            tag, picture = baseline_tag(nals, is_keyframe=False)
            self.assertEqual(0x27, tag, 'pre-03B mislabelled IDR as inter frame')
            tag, picture = fixed_decision(nals, is_keyframe=False)
            self.assertEqual(0x17, tag)
            self.assertEqual([prefix, idr], picture)

    def test_parameter_set_only_access_unit_emits_no_picture_packet(self):
        nals = extract_nals(annex_b(bytes([0x67, 0x42]), bytes([0x68, 0xCE])))
        self.assertIsNone(fixed_decision(nals, is_keyframe=False))

    def test_plain_idr_and_p_slice_are_unchanged(self):
        idr = bytes([0x65, 0x11])
        self.assertEqual((0x17, [idr]), fixed_decision(extract_nals(annex_b(idr)), False))
        non_idr = bytes([0x41, 0x22])
        self.assertEqual((0x27, [non_idr]), fixed_decision(extract_nals(annex_b(non_idr)), False))
        self.assertEqual((0x17, [non_idr]), fixed_decision(extract_nals(annex_b(non_idr)), True))

    def test_production_h264_packet_implements_the_filter_and_idr_scan(self):
        text = H264_PACKET.read_text()
        self.assertIn('val pictureNals = nals.filter { nal ->', text)
        self.assertIn('kind != VideoNalType.SPS.value && kind != VideoNalType.PPS.value', text)
        self.assertIn('pictureNals.any { ((it.get(0) and 0x1F).toInt()) == VideoNalType.IDR.value }', text)
        self.assertIn('if (pictureNals.isEmpty()) return', text)
        self.assertNotIn('val type: Int = (nals[0].get(0) and 0x1F).toInt()', text)


class Phase03BBlurAndPrecisionTest(unittest.TestCase):
    def test_portrait_background_blur_radius_was_asymmetric(self):
        # 1080x1920 portrait output, 16:9 landscape capture stretched to cover.
        width, height, sw, sh = 1080, 1920, 1080, 608
        cover_width = height * (sw / sh)  # 3410.5 px FBO span for one UV unit
        radius_fraction = 0.005 + 0.075 * 0.55
        radius_px = radius_fraction * min(width, height)
        taps = 4.0
        baseline_x_px = (radius_px / sw / taps) * cover_width
        baseline_y_px = (radius_px / height / taps) * height
        fixed_x_px = (radius_px / cover_width / taps) * cover_width
        fixed_y_px = (radius_px / height / taps) * height
        self.assertGreater(baseline_x_px / baseline_y_px, 3.0)
        self.assertAlmostEqual(fixed_x_px / fixed_y_px, 1.0, places=6)
        self.assertAlmostEqual(fixed_x_px, radius_px / taps, places=6)

    def test_all_active_video_fragment_shaders_use_conditional_highp(self):
        shaders = [DIRECT_RENDERER, OUTPUT_GL_PROGRAM, SDR_FILTER, CAMERA_GLSL, SIMPLE_GLSL]
        for path in shaders:
            with self.subTest(shader=path.name):
                text = path.read_text()
                self.assertIn('#ifdef GL_FRAGMENT_PRECISION_HIGH', text)
                self.assertIn('precision highp float;', text)
                self.assertIn('#else', text)
                self.assertIn('precision mediump float;', text)
                self.assertIn('#endif', text)
        self.assertNotIn('precision mediump float;\n            uniform $sampler',
                         DIRECT_RENDERER.read_text())

    def test_fp16_uv_quantisation_motivates_highp_at_1080p_and_1440p(self):
        # IEEE binary16 has a 10-bit significand: spacing just below 1.0 is 2^-11.
        fp16_step = 2.0 ** -11
        for short_edge in (1080, 1440):
            px_error = fp16_step * short_edge
            self.assertGreater(px_error, 0.5)
            # highp (fp32, 23-bit significand) error stays far below a pixel.
            self.assertLess(2.0 ** -24 * short_edge, 0.001)

    def test_direct_scene_blur_helper_is_pure_and_bounded(self):
        text = DIRECT_RENDERER.read_text()
        self.assertIn('internal object DirectSceneBlur', text)
        self.assertIn('fun stepUv(radiusPx: Float, sampledSpanPx: Float): Float', text)
        self.assertIn('blurX = DirectSceneBlur.stepUv(radiusPx, cover.width)', text)
        self.assertIn('blurY = DirectSceneBlur.stepUv(radiusPx, height.toFloat())', text)
        self.assertNotIn('/ sw.coerceAtLeast(1) / 4f', text)


class Phase03BEncoderAndRecoveryTest(unittest.TestCase):
    def test_both_encoder_paths_request_bt709_and_cbr_capable_rate_control(self):
        pipeline = OUTPUT_PIPELINE.read_text()
        service = SERVICE.read_text()
        self.assertIn('stream.forceBt709Color(true)', service)
        self.assertIn('MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709', pipeline)
        self.assertIn('MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO', pipeline)
        self.assertIn('MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED', pipeline)
        self.assertIn('CodecUtil.isCBRModeSupported(codecInfo, MediaFormat.MIMETYPE_VIDEO_AVC)', pipeline)
        self.assertIn('MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR', pipeline)
        self.assertIn('spsColorPatcher.patchSpsNalColorToBt709', pipeline)
        self.assertEqual(2, pipeline.count('applyBitrateMode(format, hardware)'))
        self.assertEqual(2, pipeline.count('configureVideoFormat(format,'))

    def test_silent_socket_stall_uses_bounded_socket_only_recovery(self):
        service = SERVICE.read_text()
        self.assertIn('"socket_write_silence"', service)
        self.assertIn('recoveryDriver.onConnectionFailed(', service)
        self.assertIn('RecoveryEffect.Publish ->', service)
        policy = POLICY.read_text()
        self.assertIn('const val MAX_ATTEMPTS = 5', policy)
        self.assertIn('const val OVERALL_TIMEOUT_MS = 120_000L', policy)

        # Deterministic replay of the bounded retry schedule for silent-socket stalls.
        delays = []
        delay = 2000
        for attempt in range(1, 6):
            delays.append(min(delay, 30_000))
            delay *= 2
        self.assertEqual([2000, 4000, 8000, 16000, 30000], delays)
        total_backoff = sum(delays)
        self.assertLess(total_backoff, 120_000)
        self.assertEqual(0, sum(1 for d in delays if d > 30_000))


if __name__ == '__main__':
    unittest.main()
