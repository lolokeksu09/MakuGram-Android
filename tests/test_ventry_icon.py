"""Regression checks for the default launcher identity and Android resources."""
import re
import sys
import tempfile
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'scripts'))
import ventry_icon as icon

ANDROID = '{http://schemas.android.com/apk/res/android}'
DEFAULT = 'DEFAULT("DefaultIcon", R.drawable.icon_background_sa, R.mipmap.icon_foreground_sa, R.string.AppIconDefault),'
AQUA = 'AQUA("AquaIcon", R.drawable.icon_4_background_sa, R.mipmap.icon_foreground_sa, R.string.AppIconAqua),'


class TestVentryIcon(unittest.TestCase):
    def setUp(self):
        tree = tempfile.TemporaryDirectory()
        self.addCleanup(tree.cleanup)
        self.root = Path(tree.name)
        self.res = self.root / 'TMessagesProj/src/main/res'
        self.selector = self.root / 'TMessagesProj/src/main/java/org/telegram/ui/LauncherIconController.java'
        self.selector.parent.mkdir(parents=True)
        self.selector.write_text(DEFAULT + '\n' + AQUA)
        self.alt = self.res / 'mipmap-anydpi-v26/icon_4_launcher.xml'
        self.alt.parent.mkdir(parents=True)
        self.alt.write_text('Unrelated artwork')

    def test_icon_family(self):
        # Sparse checkouts obtain all missing resources from the pinned git tree.
        with patch.object(icon, 'BLOBS', {p: icon.blob_id(self.selector.read_bytes() if p == icon.SELECTOR else b'<original/>')
                                        for p in icon.BLOBS}), \
                patch.object(icon.subprocess, 'check_output', return_value=b'<original/>') as git:
            icon.apply(self.root)
        self.assertEqual(git.call_count, 4)
        self.assertEqual(self.alt.read_text(), 'Unrelated artwork')
        self.assertEqual(self.selector.read_text().splitlines()[1], AQUA)
        self.assertIn('R.drawable.ventry_foreground', self.selector.read_text())
        for module, name in [('TMessagesProj', 'ic_launcher'), ('TMessagesProj', 'ic_launcher_round'),
                             ('TMessagesProj_AppStandalone', 'ic_launcher_sa')]:
            res = self.root / module / 'src/main/res'
            adaptive = ET.parse(res / f'mipmap-anydpi-v26/{name}.xml').getroot()
            self.assertEqual(adaptive.tag, 'adaptive-icon')
            self.assertEqual([child.tag for child in adaptive], ['background', 'foreground', 'monochrome'])
            for child in adaptive:
                ref = child.get(ANDROID + 'drawable')
                self.assertEqual(ref, '@drawable/ventry_' + child.tag)
                ET.parse(self.res / (ref[1:] + '.xml'))
            self.assertEqual(ET.parse(res / f'mipmap-anydpi-v23/{name}.xml').getroot().tag, 'vector')
        for name, dp in [('ventry_mark', 48), ('ventry_feed', 134), ('ventry_translate', 134), ('ventry_glyph', 24), ('tg_splash_320', 288),
                         ('ventry_foreground', 108), ('ventry_monochrome', 108)]:
            vector = ET.parse(self.res / f'drawable/{name}.xml').getroot()
            self.assertEqual(vector.get(ANDROID + 'width'), f'{dp}dp')
            self.assertEqual(vector.get(ANDROID + 'height'), f'{dp}dp')
            colors = {child.get(ANDROID + attr) for child in vector.iter('path')
                      for attr in ('fillColor', 'strokeColor') if child.get(ANDROID + attr)}
            if name in ('ventry_glyph', 'ventry_monochrome'):
                self.assertEqual(colors, {'#FFFFFF'})
            else:
                self.assertIn('#FFFFFF', colors)
                self.assertIn('#79D9FF', colors)

    def test_repository_art_matches_android_vectors(self):
        root = Path(__file__).resolve().parents[1]
        readme = (root / 'README.md').read_text(encoding='utf-8')
        self.assertIn('docs/brand/cover.jpg', readme)
        cover = (root / 'docs/brand/cover.jpg').read_bytes()
        self.assertTrue(cover.startswith(b'\xff\xd8') and cover.endswith(b'\xff\xd9'))
        self.assertLess(len(cover), 1_000_000)
        for name, background, scale in [('icon', icon.TILE, 1.27), ('splash', icon.SPLASH_DISC, 0.86)]:
            link = f'docs/brand/{name}.svg'
            self.assertIn(link, readme)
            svg = ET.parse(root / link).getroot()
            self.assertEqual(svg.get('viewBox'), '0 0 108 108')
            self.assertEqual([(p.get('fill'), p.get('d')) for p in svg.findall('.//{*}path')],
                             [(icon.COBALT, background), *icon.WINGS])
            self.assertTrue(any(g.get('transform') == f'translate(54 54) scale({scale}) translate(-54 -54)'
                                for g in svg.findall('.//{*}g')))

    def test_upstream_drift_is_rejected_before_writing(self):
        with patch.object(icon.subprocess, 'check_output', return_value=b'changed'):
            with self.assertRaisesRegex(ValueError, 'upstream mismatch'):
                icon.apply(self.root)
        self.assertFalse((self.res / 'drawable/ventry_mark.xml').exists())
        self.assertEqual(self.selector.read_text(), DEFAULT + '\n' + AQUA)

    def test_upstream_inputs_are_in_sparse_checkout(self):
        workflow = (Path(__file__).resolve().parents[1] / '.github/workflows/verify.yml').read_text()
        for path in icon.BLOBS:
            self.assertIn(f"'/{path.as_posix()}'", workflow)

    def test_foreground_is_inside_adaptive_safe_circle(self):
        # A quadratic Bézier lies inside the convex hull of its control points.
        for _, path in icon.WINGS:
            x = y = None
            for command, args in re.findall(r'([A-Za-z])([^A-Za-z]*)', path):
                self.assertIn(command, ('M', 'L', 'H', 'Q', 'Z'))
                points = list(map(float, args.split()))
                if command == 'H':
                    points.append(y)
                for x, y in zip(points[::2], points[1::2]):
                    self.assertLessEqual((x - 54) ** 2 + (y - 54) ** 2, 33 ** 2)


if __name__ == '__main__':
    unittest.main()
