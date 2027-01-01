"""Delay guards are owner-scoped and change only when their own switch changes."""
from pathlib import Path
import subprocess
import tempfile
import unittest

SRC = Path(__file__).resolve().parents[1] / "src/org/telegram/ventrygram"


class GhostChanges(unittest.TestCase):
    def test_apply_and_stale_callbacks(self):
        code = (SRC / "Port120.java").read_text()
        start = code.index("    private static final int[] activityGenerations")
        logic = code[start:code.index("    public static void makuAfterSend", start)]
        java = """class Fixture {
            static class UserConfig { static final int MAX_ACCOUNT_COUNT=4; static int selectedAccount=0; }
            static long owner(int a) { return a==0 ? 31L : 32L; }
            static class SharedPreferences { int mask; }
            static class DesktopOptions {
                static final int HIDE_ACTIVITY=8;
                static int mask(SharedPreferences p){return p.mask;}
                static void setMask(SharedPreferences p,int mask){p.mask=mask;}
            }
            static class MessagesController {
                static int changes;
                static MessagesController getInstance(int a){return new MessagesController();}
                void makuPresenceChanged(long id){changes++;}
            }
        """ + logic + """
            public static void main(String[] args) {
                SharedPreferences p=new SharedPreferences();
                applyGhost(0,32,p,15);
                applyGhost(1,32,p,15);
                assert p.mask==0 && activityGeneration(0)==0 && readGeneration(1)==0;
                int a=0, r=0, online=0;
                for(int from=0;from<16;from++)for(int to=0;to<16;to++) {
                    for(int next:new int[]{from,to}) {
                        int diff=p.mask ^ next;
                        applyGhost(0,31,p,next);
                        if((diff&1)!=0)online++;
                        if((diff&2)!=0)r++;
                        if((diff&8)!=0)a++;
                        assert p.mask==next && MessagesController.changes==online;
                        assert activityGeneration(0)==a && readGeneration(0)==r;
                        assert activityGeneration(1)==0 && readGeneration(1)==0;
                    }
                }
            }
        }"""
        with tempfile.TemporaryDirectory() as work:
            f = Path(work) / "Fixture.java"
            f.write_text(java)
            subprocess.run(["javac", "-d", work, str(f)], check=True)
            subprocess.run(["java", "-ea", "-cp", work, "Fixture"], check=True)


if __name__ == "__main__":
    unittest.main()
