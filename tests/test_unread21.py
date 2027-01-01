"""Exercise the actual generated draw branch without any Telegram account or traffic."""
from pathlib import Path
import tempfile
import subprocess
import sys
import unittest

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
import design20

SAMPLE = """    private int ventryPinTint;
        updateHelper.updateAnimationValues();
                float y = getMeasuredHeight() - 1 - rightFragmentOffset * rightFragmentOpenedProgress;
canvas.drawLine(0, y, getMeasuredWidth() - left, y, Theme.dividerPaint);
canvas.drawLine(left, y, getMeasuredWidth(), y, Theme.dividerPaint);
"""
class UnreadTest(unittest.TestCase):
    def test_draw_boundaries(self):
        code = design20.cell(SAMPLE).split('updateHelper.updateAnimationValues();')[1].split('float y =')[0]
        self.assertNotIn('new ', code)
        with tempfile.TemporaryDirectory() as work:
            path = Path(work) / 'Probe.java'
            path.write_text(JAVA.replace('/* DRAW */', code))
            subprocess.run(['javac', '--release', '17', '-d', work, path], check=True)
            subprocess.run(['java', '-ea', '-cp', work, 'org.telegram.ventrygram.Probe'], check=True)

JAVA = """
package org.telegram.ventrygram;
class VentryStyle {static boolean unreadMark(int account){return account==1;}}
class LocaleController {static boolean isRTL;}
class Theme {
    static int key_chats_unreadCounter=1;
    static int getColor(int key,Object rp){assert key==1;return 23;}
}
class Probe {
    boolean isDialogCell=true, isTopic, drawCount=true, drawCount2=true, isHiddenInCommunity, isSelected, muted;
    int currentDialogFolderId, currentAccount=1;
    float translationX, rightFragmentOpenedProgress, collapseOffset;
    Object customDialog,resourcesProvider;
    Probe ventryUnreadPaint=this, canvas=this;
    int dp(int d){return d*3;}
    int getMeasuredWidth(){return 1080;}
    int getMeasuredHeight(){return 210;}
    void setColor(int color){assert color==23;}
    boolean isCounterMuted(){return muted;}
    int drawn;
    void drawRoundRect(float x, float y, float end, float bottom, float rx, float ry, Probe p){
        assert x==(LocaleController.isRTL?1068:3) && end-x==9 && y==72 && bottom==138;
        drawn++;
    }
    void test(int count) {
        drawn=0;
        /* DRAW */
        assert drawn==count;
    }
    public static void main(String[] args) {
        Probe r=new Probe(); r.test(1); LocaleController.isRTL=true; r.test(1);
        r.muted=true; r.test(0); r.muted=false;
        r.drawCount=false; r.test(0); r.drawCount=true;
        r.drawCount2=false; r.test(0); r.drawCount2=true;
        r.currentAccount=0; r.test(0); r.currentAccount=1;
        r.isTopic=true; r.test(0); r.isTopic=false;
        r.isSelected=true; r.test(0); r.isSelected=false;
        r.translationX=12; r.test(0); r.translationX=0;
        r.isHiddenInCommunity=true; r.test(0); r.isHiddenInCommunity=false;
        r.currentDialogFolderId=1; r.test(0); r.currentDialogFolderId=0;
        r.customDialog=r; r.test(0); r.customDialog=null; r.test(1);
    }
}
"""

if __name__ == '__main__':
    unittest.main()
