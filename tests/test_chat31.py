# SPDX-License-Identifier: GPL-3.0-only
from pathlib import Path
import tempfile
import subprocess
import unittest

ROOT = Path(__file__).resolve().parents[1]
J = ROOT / 'src/org/telegram/ventrygram'

class Chat31(unittest.TestCase):
    def test_scoped_live_edit_history(self):
        with tempfile.TemporaryDirectory() as work:
            folder = Path(work)
            (folder/'VentryRevisions.java').write_text((J/'VentryRevisions.java').read_text())
            (folder/'Test.java').write_text("""
package org.telegram.ventrygram;
import java.util.*;
public class Test {
    public static void main(String[] args) {
        VentryRevisions log=new VentryRevisions();
        log.edit(9,-3,15,2,100,0,110,"First","Second");
        assert log.get(8,-3,15,2,100).isEmpty();
        assert log.get(9,-4,15,2,100).isEmpty();
        assert log.get(9,-3,15,3,100).isEmpty();
        assert log.get(9,-3,15,2,101).isEmpty();
        log.edit(9,-3,15,2,100,0,110,"First","Second");
        log.edit(9,-3,15,2,100,110,111,"Second","Second");
        log.edit(9,-3,15,2,100,111,110,"Second","Undo");
        var before=log.get(9,-3,15,2,100);
        assert before.size()==1 && before.get(0).text.equals("First") && before.get(0).time==100;
        log.edit(9,-3,15,2,100,110,110,"Second","Third");
        assert log.get(9,-3,15,2,100).get(0).text.equals("Second");
        for(int i=1;i<=20;i++) log.edit(9,-3,15,2,100,110+i,111+i,"before"+i,"after"+i);
        assert log.get(9,-3,15,2,100).size()==5;
        log.remove(15);
        assert log.get(9,-3,15,2,100).isEmpty();
        for(int i=1;i<=60;i++) log.edit(9,-3,i,2,100,0,110,"old","new");
        assert log.get(9,-3,1,2,100).isEmpty();
        assert log.get(9,-3,60,2,100).size()==1;
        log.clear();
        assert log.get(9,-3,60,2,100).isEmpty();
    }
}""")
            subprocess.run(['javac','--release','17','-d',work,'Test.java','VentryRevisions.java'],cwd=work,check=True)
            subprocess.run(['java','-ea','-cp',work,'org.telegram.ventrygram.Test'],cwd=work,check=True)

    def test_history_guards_and_no_storage(self):
        src=(J/'VentryEdits.java').read_text()
        for token in ['ttl_period','destroyTime','m.translated','m.messageOwner.fwd_from',
                      'TL_messageEntitySpoiler','VentryChatActions.canUse(chat, old)',
                      'VentryChatActions.canUse(chat, next)','Rules.privacyChanged','!enabled(prefs)']:
            self.assertIn(token,src)
        self.assertNotIn('.edit().put',src)
        actions=(ROOT/'scripts/chat_actions30.py').read_text()
        for token in ['ventryEdits.removed(','ventryEdits.clear()', 'ventryEdits.replace(',
                      'case 21833:', 'onPause()', 'onFragmentDestroy()']:
            self.assertIn(token,actions)

    def test_explicit_actions(self):
        src=(J/'VentryChatActions.java').read_text()
        self.assertIn('filterBookmarks(',src)
        self.assertIn('bridge.edits()',src)
        self.assertIn('sameTranslation(source, edited, text, provider)',src)
        extras=(J/'VentryMessagePanel.java').read_text()
        for item in ['CalendarContract.Events.CONTENT_URI','Intent.ACTION_INSERT','cancelRequest(',
                     'TLMethod_messages_translateText','!allowed.getAsBoolean()', 'request.id.add(']:
            self.assertIn(item, extras)
        self.assertNotIn('request.text.add(', extras)
        self.assertNotIn('sendMessage(',extras)

    def test_typed_translation_request_lifecycle(self):
        src=(J/'VentryMessagePanel.java').read_text()
        action=src[src.index('    static void translate('):src.index('    /** Opens the calendar editor')]
        with tempfile.TemporaryDirectory() as work:
            folder=Path(work)
            (folder/'Test.java').write_text("""
import java.util.*;
import java.util.function.*;
class Test {
    static class View {
        interface OnAttachStateChangeListener {
            void onViewAttachedToWindow(View v);
            void onViewDetachedFromWindow(View v);
        }
    }
    static class TextView extends View {
        boolean attached=true; String text; Runnable timeout; OnAttachStateChangeListener listener;
        void addOnAttachStateChangeListener(OnAttachStateChangeListener l) { listener=l; }
        void removeOnAttachStateChangeListener(OnAttachStateChangeListener l) { assert listener==l; listener=null; }
        boolean isAttachedToWindow(){return attached;}
        void removeCallbacks(Runnable t) {assert timeout==t; timeout=null;}
        void postDelayed(Runnable t,long ms){timeout=t;assert ms>0;}
        void setText(String s){text=s;}
    }
    static class TextUtils{static boolean isEmpty(String s){return s==null||s.isEmpty();}}
    static class TLMethod_messages_translateText { int flags; Object peer; ArrayList<Integer> id; String to_lang; }
    static class MessagesController {
        static MessagesController getInstance(int a){assert a==2;return new MessagesController();}
        Object getInputPeer(long id){return id;}
    }
    static class AndroidUtilities{static void runOnUIThread(Runnable r){r.run();}}
    static class Translation {
        final String text="Привет";
        final List<Translation> result=List.of(this);
    }
    static class ConnectionsManager {
        static ConnectionsManager current;
        BiConsumer<Translation,Object> reply;
        boolean cancelled;
        static ConnectionsManager getInstance(int a){assert a==2;return current;}
        int sendRequestTyped(TLMethod_messages_translateText req,Consumer<Runnable> runner,BiConsumer<Translation,Object> cb){
            assert req.peer.equals(-9L) && req.flags==1 && "ru".equals(req.to_lang) && req.id.equals(List.of(23));
            reply=cb;return 45;
        }
        void cancelRequest(int token,boolean notify){assert token==45 && !cancelled;cancelled=true;}
    }
""" + action + """
    public static void main(String[] args) {
        for(int event=0;event<7;event++){
            var net=ConnectionsManager.current=new ConnectionsManager();
            var view=new TextView();boolean[] ok={event!=1};int[] fallback={0};
            translate(2,-9,23,"ru",view,()->ok[0],()->fallback[0]++);
            if(event==1){assert net.reply==null;continue;}
            if(event==2)ok[0]=false;
            if(event==3){view.attached=false;view.listener.onViewDetachedFromWindow(view);}
            if(event==4)view.timeout.run();
            if(event==5)net.reply.accept(null,new Object());
            if(event==6)net.reply.accept(null,null);
            net.reply.accept(new Translation(),null);
            assert (event==0)=="Привет".equals(view.text);
            assert fallback[0]==(event>=4 ? 1:0);
            assert net.cancelled==(event==3||event==4);
            assert view.listener==null && view.timeout==null;
        }
    }
}
""")
            subprocess.run(['javac','--release','17','Test.java'],cwd=work,check=True)
            subprocess.run(['java','-ea','Test'],cwd=work,check=True)

if __name__ == '__main__':
    unittest.main()
