"""Studio 2.1 draft isolation and visual contrast for all chat preview colors."""
from pathlib import Path
import subprocess
import tempfile
import unittest

SRC = Path(__file__).resolve().parents[1] / "src/org/telegram/ventrygram"


class StudioPreviewTest(unittest.TestCase):
    def test_reset_and_chat_colors(self):
        with tempfile.TemporaryDirectory() as work:
            scratch = Path(work)
            data = (SRC / "VentryStudioData.java").read_text()
            style = (SRC / "VentryStyle.java").read_text()
            palette = style[style.index("    static final int[] DAY"):style.index("    private static volatile")]
            method = style[style.index("    private static double channel("):style.index("    private static int tone(")]
            (scratch / "VentryStudioData.java").write_text(data)
            (scratch / "StudioPreviewCheck.java").write_text(
                "package org.telegram.ventrygram;\nclass VentryStyle {\n" + palette + method + "}\n" + CHECK)
            subprocess.run(["javac", "--release", "17", "-d", work, "VentryStudioData.java",
                            "StudioPreviewCheck.java"], cwd=work, check=True)
            subprocess.run(["java", "-ea", "-cp", work, "org.telegram.ventrygram.StudioPreviewCheck"],
                           cwd=work, check=True)

    def test_preview_controls_are_local(self):
        studio = (SRC / "VentryStudio.java").read_text()
        for tag in ("studio-list", "studio-chat", "studio-show-list", "studio-show-chat", "studio-reset", "studio-night"):
            self.assertIn('"' + tag + '"', studio)
        view = studio[studio.index("    private final class Preview"):studio.index("    private void save(")]
        for token in ("VentrySettings.prefs", ".edit()", "MessagesController", "UserConfig", "getUser("):
            self.assertNotIn(token, view)
        self.assertIn("update(saved.copy())", studio)
        self.assertIn("!saved.matches(draft)", studio)


CHECK = r"""
class StudioPreviewCheck {
    static double luma(int c) {
        double l = .05;
        for (double weight : new double[]{.0722, .7152, .2126}) {
            double channel = (c & 255) / 255.0;
            l += weight * (channel <= .04045 ? channel/12.92 : Math.pow((channel+.055)/1.055, 2.4));
            c >>>= 8;
        }
        return l;
    }
    static void readable(int a, int b) {
        double ratio = Math.max(luma(a),luma(b)) / Math.min(luma(a),luma(b));
        assert ratio >= 4.5 : ratio + " " + Integer.toHexString(a) + " " + Integer.toHexString(b);
    }
    static void switchContrast(int surface, int accent) {
        for (int track : new int[]{VentryStyle.toggleTrack(surface, accent, true),
                                  VentryStyle.toggleTrack(surface, accent, false)}) {
            for (int adjacent : new int[]{surface, VentryStyle.toggleThumb(track)}) {
                double ratio = Math.max(luma(track),luma(adjacent)) / Math.min(luma(track),luma(adjacent));
                assert ratio >= 3 : "switch " + ratio + " " + Integer.toHexString(surface);
            }
        }
    }
    public static void main(String[] args) throws Exception {
        switchContrast(0xffffffff,0xff294fca);
        switchContrast(0xff171b24,0xffa4baff);
        switchContrast(0xff000000,0xffa4baff);
        for (int gray=0;gray<256;gray++) switchContrast(0xff000000 | gray*0x010101,0xff808080);
        for (int id=1; id<=5; id++) for (int index=0; index<5; index++) {
            VentryStudioData saved = VentryStudioData.defaults(id, index);
            byte[] baseline = saved.encode();
            for (int field=0; field<4; field++) {
                VentryStudioData draft = saved.copy();
                assert saved.matches(draft) && draft.matches(saved);
                draft.values[field] = VentryStudioData.MIN[field];
                assert !saved.matches(draft);
                assert java.util.Arrays.equals(saved.encode(), baseline);
                VentryStudioData reset = saved.copy();
                assert java.util.Arrays.equals(reset.encode(), baseline);
                assert !reset.matches(draft);
            }
            assert !saved.matches(VentryStudioData.defaults(id,(index+1)%5));
            assert !saved.matches(new VentryStudioData(id%5+1,index,saved.values));
            for (boolean dark : new boolean[]{true,false}) for (int opacity=55; opacity<=100; opacity++) {
                int surface = VentryStyle.palette(id,dark,VentryStyle.SURFACE,opacity,index);
                int ink = VentryStyle.palette(id,dark,VentryStyle.TEXT,opacity,index);
                int muted = VentryStyle.palette(id,dark,VentryStyle.MUTED,opacity,index);
                int accent = (dark ? VentryStyle.NIGHT : VentryStyle.DAY)[index];
                switchContrast(surface,accent);
                int out = VentryStudioData.outgoing(surface, accent, dark);
                assert out != surface && (out >>> 24)==255;
                readable(ink, out);
                readable(ink, VentryStyle.palette(id,dark,VentryStyle.BACKDROP,opacity,index));
                readable(ink, surface);
                readable(muted, surface);
                readable(accent, surface);
                readable(dark ? 0xff09101e : 0xffffffff, accent);
            }
        }
    }
}
"""
if __name__ == "__main__":
    unittest.main()
