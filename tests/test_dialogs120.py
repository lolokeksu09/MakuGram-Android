# SPDX-License-Identifier: GPL-3.0-only
"""Regression checks for the pinned overlay's projection of a mixed private/public batch."""
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'scripts'))
import dialogs120


class LocalFolders(unittest.TestCase):
    def test_controller_projection(self):
        # Independent reduced controller; compile the actual generated Java guards.
        fixture = '''
package org.telegram.makugram;
import java.util.*;
class MakuDialogs {
    static Set<String> secretIds(int a) {
        return a == 0 ? Collections.singleton("-17") : Collections.emptySet();
    }
    static boolean isSecret(int a, long did) {return secretIds(a).contains(Long.toString(did));}
}
class Controller {
    int currentAccount;
    static class MessageObject {
        long id;
        MessageObject(long d) {id=d;}
        MessageObject(int account, long message,boolean x,boolean y){id=message;}
        long getDialogId(){return id;}
    }
    static class StoryNotification {
        long dialogId;
        StoryNotification(long d){dialogId=d;}
    }
    ArrayList<MessageObject> pushMessages = new ArrayList<>();
    ArrayList<StoryNotification> storyPushMessages = new ArrayList<>();
    int posted;
    boolean hidden;
    static class FileLog {static void d(String s){}}
    void hideNotifications(){hidden=true;}
    void incoming(ArrayList<MessageObject> messageObjects) {
        final ArrayList<MessageObject> makuVisible = new ArrayList<>(messageObjects);
        pushMessages.addAll(makuVisible);
    }
    class Ids { int size(){return 0;} long keyAt(int i){return -17;} }
    public void processLoadedUnreadMessages(ArrayList<MessageObject> push, ArrayList<StoryNotification> stories) {
        Ids dialogs = new Ids();
        for (long message : new long[]{-17,11}) {
            MessageObject messageObject = new MessageObject(currentAccount, message, false, false);
            pushMessages.add(messageObject);
        }
        for (int a=0;a<dialogs.size();a++) {
            long dialog_id = dialogs.keyAt(a);
        }
        for (int a=0;a<push.size();a++) {
            MessageObject messageObject = push.get(a);
            pushMessages.add(messageObject);
        }
        for (StoryNotification notification:stories) {
            long dialogId = notification.dialogId;
            storyPushMessages.add(notification);
        }
            int pushDialogsCount = pushDialogs.size();
    }
    ArrayList<Integer> pushDialogs = new ArrayList<>();
    private void showOrUpdateNotification(boolean notifyAboutLast) {
        posted=pushMessages.size()+storyPushMessages.size();
    }
    private void extra() {
        FileLog.d("showExtraNotifications pushMessages.size()=" + pushMessages.size());
    }
    static class Pair<A,B> {}
    private Pair<Integer, Boolean> parseStoryPushes(ArrayList<String> names, ArrayList<Object> avatars) {
        return null;
    }
    public static void main(String[] args) {
        Controller c=new Controller();
        ArrayList<MessageObject> all=new ArrayList<>(Arrays.asList(new MessageObject(-17),new MessageObject(11)));
        ArrayList<StoryNotification> stories=new ArrayList<>(Arrays.asList(new StoryNotification(-17),new StoryNotification(11)));
        c.incoming(all);
        if(c.pushMessages.size()!=1 || c.pushMessages.get(0).id!=11 || all.size()!=2)throw new AssertionError();
        c.processLoadedUnreadMessages(all,stories);
        if(c.pushMessages.size()!=3 || c.storyPushMessages.size()!=1)throw new AssertionError();
        c.pushMessages.clear(); c.storyPushMessages.clear();
        c.pushMessages.add(all.get(0)); c.storyPushMessages.add(stories.get(0));
        c.showOrUpdateNotification(false);
        if(!c.hidden || c.posted!=0 || c.pushMessages.isEmpty())throw new AssertionError();
        c.currentAccount=1;
        c.showOrUpdateNotification(false);
        if(c.posted!=2)throw new AssertionError();
    }
}
'''
        result = dialogs120._notifications(fixture)
        with tempfile.TemporaryDirectory() as tmp:
            f = Path(tmp) / 'Controller.java'
            f.write_text(result, encoding='utf-8')
            subprocess.run(['javac', '-d', tmp, str(f)], check=True)
            subprocess.run(['java', '-cp', tmp, 'org.telegram.makugram.Controller'], check=True)

    def test_unrecognized_anchor_is_rejected(self):
        for fn in (dialogs120._adapter, dialogs120._dialogs, dialogs120._search,
                   dialogs120._notifications, dialogs120._launch, dialogs120._profile, dialogs120._cell):
            with self.assertRaises(ValueError):
                fn('unknown revision')


if __name__ == '__main__':
    unittest.main()
