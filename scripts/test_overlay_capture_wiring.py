#!/usr/bin/env python3
"""Check real overlay flag wiring; Android screenshot behavior requires a device."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
APP = ROOT / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer'

class OverlayCaptureWiring(unittest.TestCase):
    def test_real_expanded_window_does_not_secure_the_display(self):
        service = (APP / 'overlay/FloatingControlService.kt').read_text()
        bubble = service.split('private fun createBubble()', 1)[1].split('private fun attachWindowDrag(', 1)[0]
        self.assertIn('WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or', bubble)
        self.assertIn('WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN', bubble)
        self.assertIn('createPanel(type, overlayFlags)', bubble)
        self.assertNotIn('FLAG_SECURE', bubble)
        panel = service.split('private fun createPanel(', 1)[1].split('private fun sectionLabel(', 1)[0]
        self.assertIn('panelWindowFlags(flags), PixelFormat.TRANSLUCENT', panel)
        self.assertIn('attachOverlay(root, lp)', panel)
        self.assertNotIn('FLAG_SECURE', panel)
        dynamic = service.split('private fun panelWindowFlags(', 1)[1].split('private fun applyPanelLayout(', 1)[0]
        self.assertNotIn('FLAG_SECURE', dynamic)
        self.assertIn('FLAG_NOT_TOUCH_MODAL', dynamic)
        self.assertIn('FLAG_NOT_FOCUSABLE.inv()', dynamic)
        layout = service.split('private fun applyPanelLayout()', 1)[1].split('private fun ', 1)[0]
        self.assertIn('panelWindowFlags(params.flags)', layout)
        self.assertIn('updateOverlay(it, params)', layout)

    def test_compact_dashboard_still_uses_real_visible_overlay(self):
        service = (APP / 'overlay/FloatingControlService.kt').read_text()
        bubble = service.split('private fun createBubble()', 1)[1].split('private fun attachWindowDrag(', 1)[0]
        self.assertIn('createCompact(type, overlayFlags)', bubble)
        self.assertIn('OverlayChatCardsController(this, wm, type, overlayFlags', bubble)
        self.assertNotIn('compact?.visibility = View.GONE', bubble)
        privacy = (APP / 'AdvancedSettingsPage.kt').read_text()
        self.assertIn('including chat and titles', privacy)
        self.assertIn('Do not display private content while sharing your screen', privacy)

if __name__ == '__main__': unittest.main()
