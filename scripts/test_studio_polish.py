"""Source boundaries supplement (not replace) Android rendering/interaction checks."""
import unittest
from pathlib import Path
APP = Path(__file__).resolve().parents[1] / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer'
class StudioPolishTest(unittest.TestCase):
    def test_single_owner_motion(self):
        s = (APP/'StudioInteraction.kt').read_text()
        self.assertIn('ValueAnimator.areAnimatorsEnabled()', s)
        self.assertIn('LaunchedEffect(route, enabled, motion.pattern, motion.speed)', s)
        self.assertIn('LocalMgsMotion.current.enabled', s)
        self.assertIn('graphicsLayer {', s)
        self.assertNotIn('AnimatedContent(', s)
        self.assertNotIn('IGNORE_GLOBAL_SETTING', s)
        shell = (APP/'AppShell.kt').read_text()
        self.assertIn('.verticalScroll(routeScroll)', shell)
        self.assertIn('allowMotion = !state.broadcastActive', shell)
    def test_about_truthful_and_adaptive(self):
        s = (APP/'ProductPages.kt').read_text()
        for token in ['BuildConfig.VERSION_NAME', 'BuildConfig.VERSION_CODE', 'BoxWithConstraints', 'fontScale', 'AboutApproachRow', 'onBack']:
            self.assertIn(token, s)
        self.assertNotIn('2026-', s)
    def test_wallpaper_compatibility_and_geometry(self):
        s = (APP/'MgsStyle.kt').read_text()
        for key in ['AMBIENT(', 'AURORA(', 'SOFT_MATTE(', 'TACTICAL_GRID(', 'CONTOUR_SILK(', 'PRISM_BLOOM(']:
            self.assertIn(key,s)
        self.assertIn('repeat(12)', (APP/'StudioBackdrop.kt').read_text())
    def test_haptic_selection_guard(self):
        s = (APP/'ClayComponents.kt').read_text()
        self.assertIn('StudioMotionPolicy.selectionFeedback(enabled, chosen)', s)
        self.assertIn('val itemShape = RoundedCornerShape(50)', s)
if __name__ == '__main__': unittest.main()
