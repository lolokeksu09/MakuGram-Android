# SPDX-License-Identifier: GPL-3.0-only
from pathlib import Path
import subprocess
import tempfile
import unittest

SRC = Path(__file__).resolve().parents[1] / 'src/org/telegram/ventrygram'


class Feed33(unittest.TestCase):
    def test_owner_scoped_groups_upgrade_conflicts_and_limits(self):
        with tempfile.TemporaryDirectory() as out:
            prefs = Path(out) / 'SharedPreferences.java'
            prefs.write_text('''package android.content;
import java.util.*;
public class SharedPreferences {
    private final Map<String,Object> data=new HashMap<>();
    public int getInt(String k,int d) {return (Integer)data.getOrDefault(k,d);}
    public String getString(String k,String d){return (String)data.getOrDefault(k,d);}
    @SuppressWarnings("unchecked") public Set<String> getStringSet(String k,Set<String> d){return (Set<String>)data.getOrDefault(k,d);}
    public Editor edit(){return new Editor();}
    public class Editor {
        final Map<String,Object> changes=new HashMap<>();
        public Editor putInt(String k,int i){changes.put(k,i);return this;}
        public Editor putString(String k,String v){changes.put(k,v);return this;}
        public Editor putStringSet(String k,Set<String> ids){changes.put(k,new HashSet<>(ids));return this;}
        public Editor remove(String key){changes.put(key,null);return this;}
        public void apply(){changes.forEach((k,v)->{if(v==null)data.remove(k);else data.put(k,v);});}
    }
}''')
            probe = Path(out) / 'Probe.java'
            probe.write_text('''package org.telegram.ventrygram;
import android.content.SharedPreferences;
import java.util.*;
public class Probe {
    static final String KEY="v30Work.feedChannels";
    static FeedGroups open(SharedPreferences p) {return new FeedGroups(p, KEY, "Main");}
    public static void main(String[] args) {
        var a=new SharedPreferences();var b=new SharedPreferences();
        a.edit().putStringSet(KEY,Set.of("-7","-42","garbage")).apply();
        var legacy=open(a);var oldPicker=open(a);
        assert legacy.active()==0 && legacy.name(0).equals("Main") && legacy.free()==1;
        assert legacy.channels(0).equals(Set.of(-7L,-42L));
        assert !legacy.delete(0) && !legacy.switchTo(1);
        assert !legacy.save(1, "Main",Set.of("-1"));
        assert !legacy.save(1, "   ",Set.of("-1"));
        assert !legacy.save(1, "No peers",Set.of());
        assert !legacy.save(1, "Bad peers",Set.of("1","-3"));
        assert !legacy.save(1, "x".repeat(33),Set.of("-3"));
        assert !legacy.save(1, "abc"+(char)0x202e,Set.of("-3"));
        assert legacy.save(1, "  Новости  ",Set.of("-7","-9"));
        assert !oldPicker.save(1, "Overwritten",Set.of("-10"));
        assert !oldPicker.delete(1);
        var edit=open(a);
        assert edit.active()==1 && edit.name(1).equals("Новости");
        assert !edit.save(2,"новости",Set.of("-1"));
        assert edit.channels(1).equals(Set.of(-7L,-9L));
        assert edit.channels(0).equals(Set.of(-7L,-42L));
        assert open(b).active()==0 && open(b).name(1)==null && open(b).channels(1).isEmpty();
        assert edit.rename(1,"Новости мира");
        assert open(a).name(1).equals("Новости мира") && open(a).channels(1).equals(Set.of(-7L,-9L));
        assert edit.switchTo(0) && open(a).active()==0;
        assert edit.save(0,null,Set.of("-42"));
        assert open(a).channels(0).equals(Set.of(-42L));
        assert open(a).channels(1).equals(Set.of(-7L,-9L));
        assert edit.rename(0, "Работа");
        assert open(a).name(0).equals("Работа");
        for (int i=2;i<8;i++) assert edit.save(i,"Feed "+i,Set.of("-7"));
        assert edit.free()==-1 && !edit.save(8,"Overflow",Set.of("-7"));
        assert !edit.switchTo(-1);
        Set<String> many=new HashSet<>();
        for(int i=1;i<=21;i++) many.add("-"+i);
        assert !edit.save(7,null,many);
        many.remove("-21"); assert edit.save(7,null,many);
        assert open(a).channels(7).size()==20;
        assert edit.delete(7);
        assert open(a).name(7)==null && open(a).channels(7).isEmpty();
        assert open(a).active()==0 && edit.free()==7;
        assert edit.save(7,"Reuse",Set.of("-3"));
        assert open(a).channels(7).equals(Set.of(-3L));
        assert !edit.save(7,"Replacement",Set.of("-1"));
    }
}''')
            subprocess.run(['javac','--release','17','-d',out,probe,prefs,SRC/'FeedPolicy.java',
                            SRC/'FeedGroups.java'],check=True)
            subprocess.run(['java','-ea','-cp',out,'org.telegram.ventrygram.Probe'],check=True)

    def test_groups_and_frame_budget_attached(self):
        feed=(SRC/'VentryFeed.java').read_text()
        self.assertIn('groups.switchTo(',feed)
        self.assertIn('groups.rename(',feed)
        self.assertIn('groups.delete(',feed)
        self.assertIn('groups.save(',feed)
        self.assertIn('list.postOnAnimation(',feed)
        self.assertIn('list.setSelectionFromTop(',feed)
        self.assertNotIn('feedChannels',(SRC/'VentryBackupData.java').read_text())
        self.assertIn('key.startsWith(PREFIX)',(SRC/'VentryChatActions.java').read_text())

if __name__ == '__main__':
    unittest.main()
