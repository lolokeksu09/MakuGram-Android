"""Run the compact DialogCell overlay on a recycled row with the pinned drawing anchors."""
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
import dialogs120
import studio30


class CompactPreviewTest(unittest.TestCase):
    def test_preview_and_privacy(self):
        rendered = studio30.compact_lines(dialogs120._compact_preview(FIXTURE))
        with self.assertRaises(ValueError):
            dialogs120._compact_preview(rendered)
        with tempfile.TemporaryDirectory() as work:
            probe = Path(work) / 'Cell.java'
            probe.write_text(rendered, encoding='utf-8')
            policy = ROOT / 'src/org/telegram/ventrygram/CompactDialogPolicy.java'
            subprocess.run(['javac', '--release', '17', '-d', work, policy, probe], check=True)
            subprocess.run(['java', '-ea', '-cp', work, 'org.telegram.ventrygram.Cell'], check=True)

    def test_studio_retains_second_line(self):
        java = (ROOT / 'src/org/telegram/ventrygram/VentryStudio.java').read_text()
        self.assertNotIn('snippets[i].setVisibility(draft.density == 0 ? VISIBLE : GONE)', java)
        self.assertIn('copy(message, 14, false', java)


FIXTURE = """
package org.telegram.ventrygram;
class VentrySettings {
    static int mode;
    static boolean streamerForAccount(Object c,int a){return mode==1;}
    static boolean shouldConcealMessage(Object c,int a,Message m){return mode==2;}
    static boolean isFullyHiddenIncomingMessage(Object c,int a,Message m){return mode==3;}
    static boolean hideOrdinaryHistoryMessage(Object c,int a,boolean group,Message m){return group && mode==4;}
}
class VentryDialogs { static boolean isSecret(int a,long id){return VentrySettings.mode==5;} }
class Message { boolean isSecretMedia(){return VentrySettings.mode==6;} }
class SharedConfig { static boolean useThreeLinesLayout; }
class Cell {
    int currentAccount, currentDialogFolderId, currentDialogCommunityId;
    long currentDialogId=-33;
    boolean makuCompactLayout=true, makuCompactLayoutDirty, isDialogCell=true, useForceThreeLines;
    boolean makuMaskedDialogUser(){return VentrySettings.mode==7;}
    Message message=new Message();
    Object getContext(){return this;}
    Object encryptedChat, messageLayout=new Object(), messageNameString;
    boolean hasTags(){return false;}
    boolean isForumCell(){return false;}
    int thumbsCount=1, layouts, lines;
    Cell updateHelper=this;
    float typingProgres;
    boolean update(){return layouts==0;}

    private boolean ventryTight;
    int messageTop, timeTop, checkDrawTop, nameLockLeft, nameLockTop, header, thumbTop;
    Cell[] thumbImage={this};
    void setImageY(int y){ thumbTop=y; }
    void setDrawableBounds(Object a,int b,int c){}
    static class Theme { static Object dialogs_lockDrawable; }
    static class Canvas { void translate(int x,int y){} }
    float scale;
    int dp(float d){return (int)Math.ceil(d*scale);}
    void bounds() {
        timeTop=dp(SharedConfig.useThreeLinesLayout?13:16);
        checkDrawTop=dp(SharedConfig.useThreeLinesLayout?13:17);
        if (makuCompactLayout) messageTop = dp(useForceThreeLines || SharedConfig.useThreeLinesLayout ? 36 : 34);
        setDrawableBounds(Theme.dialogs_lockDrawable, nameLockLeft, nameLockTop);
        header = dp(useForceThreeLines || SharedConfig.useThreeLinesLayout ? 10 : 14);
        float muteY = dp(SharedConfig.useThreeLinesLayout ? 13.5f : 17.5f);
        int[] icons = {dp(useForceThreeLines || SharedConfig.useThreeLinesLayout ? 12.5f : 15.5f),
                dp(useForceThreeLines || SharedConfig.useThreeLinesLayout ? 12.5f : 15.5f),
                dp(useForceThreeLines || SharedConfig.useThreeLinesLayout ? 12.5f : 15.5f),
                dp(useForceThreeLines || SharedConfig.useThreeLinesLayout ? 13.5f : 16.5f),
                dp(useForceThreeLines || SharedConfig.useThreeLinesLayout ? 12 : 15)};
        Canvas canvas=new Canvas();
        int top=0;
        if (typingProgres>0) {
                    canvas.translate(0, top);
                }
                for (int i = 0; i < thumbsCount; ++i) {}
        for(int y:icons) assert y>=header && y<messageTop;
        assert muteY >= header && muteY < messageTop;
    }
    public void buildLayout() {
        if (isDialogCell) {
            boolean needUpdate = updateHelper.update();
            if (!needUpdate && !makuCompactLayoutDirty && currentDialogFolderId == 0 && currentDialogCommunityId == 0 && encryptedChat == null) {
                return;
            }
        }
        layouts++;
        if (!useForceThreeLines && !SharedConfig.useThreeLinesLayout || hasTags() || messageNameString != null) {
        }
        int messageWidth = 90; lines = choose(messageWidth, messageNameString != null ? 1 : 2);
    }
    int choose(int messageWidth, int count) {return count;}
    String draw() {
        String result="";
            if (!makuCompactLayout && messageLayout != null) {
                float typingAnimationOffset = dp(14);
                if (updateHelper.typingProgres != 1f) result+="preview";
                if (updateHelper.typingProgres > 0) result+="typing";
            }
            if (!makuCompactLayout && thumbsCount > 0 && updateHelper.typingProgres != 1f) {
                result+="thumb";
            }
        return result;
    }
    public static void main(String[] args) {
        Cell c = new Cell();
        for(float scale : new float[]{1f, 2.0f, 442/160f, 3f, 4f}) {
            c.scale=scale;
            for(boolean three : new boolean[]{true,false}) for(boolean tight : new boolean[]{true,false}) {
                SharedConfig.useThreeLinesLayout=three;
                c.ventryTight=tight;
                c.bounds();
                int height=c.dp(CompactDialogPolicy.heightDp(three,tight));
                assert c.header>0 && c.header+c.dp(20)<=c.messageTop;
                assert c.timeTop>0 && c.timeTop+c.dp(17)<=c.messageTop;
                assert c.thumbTop==c.messageTop && c.messageTop+c.dp(20)<height;
            }
        }
        c.buildLayout();
        assert c.draw().equals("previewthumb") && c.lines==1;
        c.typingProgres=1;
        assert c.draw().equals("typing");
        c.typingProgres=0;
        for(int i=1;i<=7;i++) {
            VentrySettings.mode=i;
            c.buildLayout();
            assert c.draw().isEmpty():i;
            c.typingProgres=1;
            assert c.draw().isEmpty():i;
            c.typingProgres=0;
            VentrySettings.mode=0;
            c.buildLayout();
            assert c.draw().equals("previewthumb"):i;
        }
        int n=c.layouts;
        c.buildLayout();
        assert n==c.layouts;
        c.encryptedChat=new Object();
        c.buildLayout();
        assert c.draw().isEmpty();
        c.encryptedChat=null;
        c.isDialogCell=false; // recycled as a search result
        c.makuCompactLayout=false;
        c.makuCompactLayoutDirty=true;
        c.buildLayout();
        assert c.draw().equals("previewthumb") && c.lines==2;
    }
}
"""

if __name__ == '__main__':
    unittest.main()
