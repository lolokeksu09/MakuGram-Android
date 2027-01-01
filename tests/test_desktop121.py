import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

ROOT=Path(__file__).resolve().parents[1]
J=ROOT/'src/org/telegram/ventrygram'
sys.path.insert(0,str(ROOT/'scripts'))
import desktop121 as overlay


class Desktop121(unittest.TestCase):
    def test_account_preferences_and_presence(self):
        with tempfile.TemporaryDirectory() as d:
            base=Path(d)
            source=(J/'DesktopOptions.java').read_text()
            stub='''package android.content;
import java.util.*;
public interface SharedPreferences {
    boolean contains(String key);
    boolean getBoolean(String key,boolean fallback);
    Map<String,?> getAll();
    Editor edit();
    interface Editor { Editor putBoolean(String key,boolean v); void apply(); }
}'''
            (base/'SharedPreferences.java').write_text(stub)
            (base/'DesktopOptions.java').write_text(source)
            (base/'Exercise.java').write_text('''package org.telegram.ventrygram;
import java.util.*;
import android.content.SharedPreferences;
public class Exercise implements SharedPreferences,SharedPreferences.Editor {
    Map<String,Boolean> map=new HashMap<>(); int writes;
    public Map<String,?> getAll(){return map;}
    public boolean contains(String k){return map.containsKey(k);}
    public boolean getBoolean(String k,boolean fallback){return map.getOrDefault(k,fallback);}
    public Exercise edit(){return this;}
    public Exercise putBoolean(String k,boolean b){map.put(k,b);return this;}
    public void apply(){writes++;}
    static Exercise reopen(Exercise p){
        Exercise copy=new Exercise();
        copy.map.putAll(p.map);
        DesktopOptions.initialize(copy);
        assert copy.writes==0;
        return copy;
    }
    static void typingPreference(){
        // Existing Android profiles may have a standalone choice and no ghost mask.
        for(boolean choice:new boolean[]{true,false}){
            for(int bit:new int[]{1,2,4,8,15}){
                Exercise p=new Exercise();
                p.putBoolean("hideTypingStatus",choice).putBoolean("ghostShortcut",true);
                DesktopOptions.setMask(p,bit);
                assert p.writes==1 && DesktopOptions.mask(p)==bit;
                assert p.map.get("hideTypingStatus")==((bit&8)!=0 || choice);
                Exercise restored=reopen(p);
                DesktopOptions.setMask(restored,0);
                assert restored.writes==1 && DesktopOptions.mask(restored)==0;
                assert restored.map.get("hideTypingStatus")==choice : "typing lost after "+bit;
                assert restored.map.get("ghostShortcut");
                // A later explicit edit supersedes any saved choice from the previous cycle.
                restored.putBoolean("hideTypingStatus",!choice);
                DesktopOptions.setMask(restored,8);
                DesktopOptions.setMask(restored,15);
                DesktopOptions.setMask(restored,14);
                Exercise again=reopen(restored);
                DesktopOptions.setMask(again,6);
                assert again.map.get("hideTypingStatus")==!choice;
                assert again.map.get("ghostMarkRead") && again.map.get("ghostHideStoriesView");
                assert !again.map.get("hideActivity");
                assert p.map.get("hideTypingStatus")==((bit&8)!=0 || choice);
            }
        }
        // A pre-upgrade active mask used to force the old value to true.
        for(String flag:new String[]{"ghostMode","hideActivity"}){
            Exercise legacy=new Exercise();
            legacy.putBoolean(flag,true).putBoolean("hideTypingStatus",true);
            DesktopOptions.setMask(legacy,0);
            assert !legacy.map.get("hideTypingStatus");
        }
    }
    public static void main(String[] args) {
        typingPreference();
        Exercise old=new Exercise(), p=new Exercise();
        old.putBoolean("hiddenUsersEnabled",true).putBoolean("showProfileDetails",true);
        DesktopOptions.initialize(old);
        assert old.writes==0 && old.map.size()==2;
        DesktopOptions.initialize(p);DesktopOptions.initialize(p);
        assert p.writes==1 && !p.map.get("fullHiddenUsersEnabled") && !p.map.get("massJoinRequests");
        assert p.map.get("quickBanInRequests") && !p.map.get("increaseMessageSelectLimit");
        assert p.map.get("archiveShortcut") && p.map.get("sendMediaHighQuality") && !p.map.get("panelChannels");
        assert p.map.get("muteButton") && p.map.get("quickSwitch") && p.map.get("showAdminLogButtonInTopBar");
        p.map.put("ghostMode",true);
        assert DesktopOptions.mask(p)==15;
        DesktopOptions.setMask(p,14);
        assert !p.map.get("ghostMode") && !p.map.get("ghostHideOnline") && p.map.get("ghostMarkRead");
        for (int mask=0;mask<=15;++mask) {
            DesktopOptions.setMask(p,mask);
            assert DesktopOptions.mask(p)==mask && p.map.get("ghostMode")== (mask==15);
            assert p.map.get("hideTypingStatus")==p.map.get("hideActivity");
            assert DesktopOptions.mask(old)==0;
        }
        assert !DesktopOptions.canSignal(0,0,true) && !DesktopOptions.canSignal(1,2,true);
        assert !DesktopOptions.canSignal(2,2,false) && DesktopOptions.canSignal(2,2,true);
    }
}''')
            subprocess.run(['javac','-d',d,*map(str,base.glob('*.java'))],check=True)
            subprocess.run(['java','-ea','-cp',d,'org.telegram.ventrygram.Exercise'],check=True)

    def test_online_only_around_deliberate_outbound_requests(self):
        fixture='\n'.join([overlay.SERIALIZE,overlay.REPLY,overlay.SEND])
        result=overlay.transport(fixture)
        self.assertIn('TLMethod_messages_sendMultiMedia',result)
        self.assertIn('TLMethod_messages_forwardMessages',result)
        self.assertNotIn('sendEncrypted',result)
        self.assertEqual(result.count('makuAfterSend('),2)
        self.assertLess(result.index('offline = true'),result.index(overlay.SERIALIZE))
        for bad in [fixture*2,fixture.replace(overlay.SEND,''),fixture.replace(overlay.REPLY,'')]:
            with self.assertRaises(ValueError):overlay.transport(bad)


if __name__=='__main__':unittest.main()
