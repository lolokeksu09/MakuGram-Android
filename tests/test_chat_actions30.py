# SPDX-License-Identifier: GPL-3.0-only
"""Run the production rules and check that native hooks remain opt-in and fail closed."""
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
import chat_actions30 as actions

SRC = (ROOT / 'src/org/telegram/ventrygram/VentryChatActions.java').read_text(encoding='utf-8')

CHAT_ANCHORS = (
    '            addToPolls(messageObject, old);',
    '            ArrayList<Integer> markAsDeletedMessages = (ArrayList<Integer>) args[0];\n            long channelId = (Long) args[1];',
    '        } else if (id == NotificationCenter.removeAllMessagesFromDialog) {',
    '''        } else if (id == NotificationCenter.dialogTranslate) {
            final long dialogId = (long) args[0];
            if (getDialogId() != dialogId) {
                return;
            }''',
    '    public void onPause() {',
    '    public void onFragmentDestroy() {',
    '    private void processSelectedOption(int option) {',
    '                } else if (id == 21812 || id == 21813) {',
    '                boolean makuRuMedia = "ru".equals(LocaleController.getInstance().getCurrentLocale().getLanguage());',
    '        if (showWelcomeMessageRevertOption(primaryMessage)) {',
    '            case 19122: {',
    '            if (view instanceof ChatMessageCell && ((ChatMessageCell) view).isWidgetPress()) return false;',
    '        public void onDoubleTap(View view, int position, float x, float y) {',
    '                        final boolean allowReplyOnOpenTopic = canSendMessageToTopic(message);\n                        if (',
    '            final boolean own = isCompactMode() && !SharedConfig.compactMode;',
    '        ThemeDelegate() {',
    '            if (ownCompactResources) {',
    '        public int getCurrentColor(int key, boolean ignoreAnimation) {',
)
CHAT = '\n'.join(CHAT_ANCHORS) + '\n'

CONTROLLER = '''                org.telegram.ventrygram.RecentReads.forgetDeleted(currentAccount, ((Number)args[1]).longValue(), (java.util.List<?>)args[0]);
        org.telegram.ventrygram.RecentReads.clear(logoutOwner);
'''

PROBE = r'''
    public static void main(String[] args) {
        assert Rules.securityPeer(777000L) && Rules.securityPeer(489000L) && Rules.securityPeer(489001L);
        assert !Rules.securityPeer(-777000L) && !Rules.securityPeer(719L);
        for (String key : new String[]{null, "streamerMode", "hiddenUsersEnabled", "fullHiddenUsersEntriesV1",
                "localHidden120", "ventryVaultPeers20", "hideDialogsInSearch", "hiddenDialogIds"})
            assert Rules.privacyChanged(key);
        assert !Rules.privacyChanged("ghostMode") && !Rules.privacyChanged("v30Work.templates");
        assert Rules.index(2, 3, 0) == 2;
        assert Rules.index(3, 3, 0) == 3;
        assert Rules.index(-1, 3, 0) == 0;
        assert Rules.index(42, 3, 1) == 1;
        assert Rules.limit(true, false) == 200;
        assert Rules.limit(false, false) == 32;
        assert Rules.limit(false, true) == 12;
        assert Rules.single("  Так\nточно\t✅\r\n").equals("Так точно ✅");
        assert Rules.single("\r\n\t").isEmpty();
        Locale.setDefault(Locale.forLanguageTag("tr-TR"));
        String[] tokens = Rules.words("Мир   INDIA");
        assert Rules.matches("India и мир", tokens, 3, 0, true, true, true, false);
        assert !Rules.matches("India", tokens, 3, 0, true, true, true, false);
        assert !Rules.matches("Мир", tokens, 3, 0, true, true, true, false);
        assert Rules.matches("Бот", Rules.words(""), 4, 4, false, false, false, true);
        for (int type = 1; type <= 4; type++) for (int selected = 0; selected <= 4; selected++) {
            for (int bits = 0; bits < 16; bits++) {
                boolean unreadOnly = (bits & 1) != 0, unread = (bits & 2) != 0;
                boolean unmutedOnly = (bits & 4) != 0, muted = (bits & 8) != 0;
                boolean expected = (selected == type || selected == 0)
                    && (!unreadOnly || unread) && (!unmutedOnly || !muted);
                assert Rules.matches("Чат", Rules.words("чат"), type, selected, unreadOnly, unread, unmutedOnly, muted) == expected;
            }
        }
        assert new ArrayList<>(Rules.tags(" #План, #план #IDEA Работа,idea # ")).equals(List.of("план", "idea", "работа"));
        assert Rules.tags("    #,  ").isEmpty();
        Set<Integer> ids = Set.of(0, 7, 42);
        assert Rules.deleted(0, 0, 7, ids);
        assert Rules.deleted(8300123456L, 8300123456L, 42, ids);
        assert !Rules.deleted(8300123456L, 0, 42, ids);
        assert !Rules.deleted(55, 56, 7, ids);
        assert !Rules.deleted(55, 55, 99, ids);
        assert !Rules.deleted(-1, -1, 7, ids);
        assert !Rules.deleted(0, 0, 0, ids);
    }
}
'''

# In-memory array snapshots exercise the actual Store write logic without an Android runtime.
STORE_PROBE = r'''
    static final class JSONException extends Exception {
        JSONException(String reason) { super(reason); }
    }
    static final class JSONArray {
        private static final Map<String,List<Object>> snapshots = new HashMap<>();
        final List<Object> values = new ArrayList<>();
        JSONArray() {}
        JSONArray(String token) throws JSONException {
            if ("[]".equals(token)) return;
            if (!snapshots.containsKey(token)) throw new JSONException("unknown snapshot");
            values.addAll(snapshots.get(token));
        }
        int length() { return values.size(); }
        JSONArray put(Object value) { values.add(value); return this; }
        JSONArray getJSONArray(int i) { return (JSONArray)values.get(i); }
        JSONArray optJSONArray(int i) { return getJSONArray(i); }
        @Override public String toString() {
            String token = String.valueOf(snapshots.size());
            snapshots.put(token, new ArrayList<>(values));
            return token;
        }
    }
    static final class SharedPreferences {
        final Map<String,Object> data = new HashMap<>();
        String getString(String key, String fallback) { return (String)data.getOrDefault(key, fallback); }
        SharedPreferences edit() { return this; }
        SharedPreferences putString(String key, String value) { data.put(key, value); return this; }
        void apply() {}
    }
    public static void main(String[] args) throws Exception {
        SharedPreferences accountA = new SharedPreferences(), accountB = new SharedPreferences();
        Store stale = new Store(accountA, REPLIES);
        JSONArray reply = new JSONArray().put("a").put("A");
        assert new Store(accountA, REPLIES).replace(-1, reply);
        assert new Store(accountB, REPLIES).size() == 0;
        assert new Store(accountA, FOLDERS).size() == 0;
        assert !stale.replace(-1, reply);
        assert !stale.replace(0, null);
        for (int i = 1; i < 32; ++i) assert new Store(accountA, REPLIES).replace(-1, new JSONArray().put(i).put(i));
        Store full = new Store(accountA, REPLIES);
        assert full.size() == 32 && !full.replace(-1, reply);
        assert !full.replace(32, null) && !full.replace(-2, reply);
        assert full.replace(3, reply);
        Store edited = new Store(accountA, REPLIES);
        assert edited.size() == 32 && edited.get(0) == reply;
        assert edited.replace(0, null) && !edited.replace(1, null);
        assert new Store(accountA, REPLIES).size() == 31;
        accountA.data.put(REPLIES, false);
        assert !edited.current();
        for (String bad : List.of("?", "x".repeat(262145), new JSONArray().put(reply).toString())) {
            accountA.data.put(BOOKS, bad);
            try { new Store(accountA, BOOKS); throw new AssertionError("Corrupt bookmarks accepted"); }
            catch (JSONException expected) { assert accountA.data.get(BOOKS).equals(bad); }
        }
    }
}
'''


def java_probe(source, name='Probe'):
    with tempfile.TemporaryDirectory() as work:
        filename = name + '.java'
        (Path(work) / filename).write_text('import java.util.*;\n' + source, encoding='utf-8')
        subprocess.run(['javac', '-encoding', 'UTF-8', '--release', '17', filename], cwd=work, check=True)
        subprocess.run(['java', '-ea', '-cp', work, name], cwd=work, check=True)


RULES = SRC[SRC.index('    static final class Rules'):SRC.index('    private static int number(')]


class ChatActionsTest(unittest.TestCase):
    def test_owner_cleanup_before_manual_or_revoked_reset(self):
        from features120 import logout_controller, revoke_session
        # Compile both generated revoke paths and the same layered controller as Android.
        hook = CONTROLLER.splitlines()[0]
        text = logout_controller(hook + '''
    public void performLogout(int type) {
        if (type==0) assert owner==0;
        getUserConfig().clearConfig();
    }''')
        body = actions.controller(text).split('public void performLogout(int type)')[1]
        body = body.replace('org.telegram.ventrygram.', '')
        revoke = revoke_session('getUserConfig().clearConfig();\n    controller.performLogout(0);',
                                'getUserConfig()', 'controller', '    ')
        push = revoke_session('config.clearConfig();\n    messages.performLogout(0);',
                              'config', 'messages', '    ')
        java_probe('''class Probe {
    static Set<Long> history, actions;
    static class RecentReads { static void clear(long user){history.remove(user);} }
    static class VentryChatActions { static void logout(long user){actions.remove(user);} }
    long owner=101;
    int clears;
    Probe getUserConfig(){return this;}
    long getClientUserId(){return owner;}
    void clearConfig(){owner=0;clears++;}
    public void performLogout(int type)''' + body + '''
    void revoke(){Probe controller=this; ''' + revoke + '''}
    void push(){Probe messages=this; ''' + push + '''}
    public static void main(String[] args) {
        for(int path=0;path<3;path++) {
            Probe c=new Probe();
            history=new HashSet<>(Set.of(101L,202L));actions=new HashSet<>(history);
            if(path==0)c.performLogout(1);else if(path==1)c.revoke();else c.push();
            assert c.clears==1 && c.owner==0;
            assert history.equals(Set.of(202L)) && actions.equals(history);
            c.revoke();
            assert history.equals(Set.of(202L)) && actions.equals(history);
        }
    }
}''')

    def test_production_filtering_tags_and_deletion(self):
        java_probe('class Probe {\n' + RULES + PROBE)

    def test_local_store_owner_limits_stale_edits_and_corruption(self):
        declarations = SRC[SRC.index('    private static final String PREFIX'):SRC.index('    private static final String[] LANGUAGES')]
        store = SRC[SRC.index('    private static int limit('):SRC.index('    private Store store(')]
        java_probe('class VentryChatActions {\n' + declarations + RULES + store + STORE_PROBE, 'VentryChatActions')

    def test_menu_and_gesture_dispatch(self):
        chat = actions.chat(CHAT)
        self.assertEqual(chat.count('options.add(21832)'), 1)
        self.assertEqual(chat.count('case 21832:'), 1)
        self.assertEqual(chat.count('id == 21831'), 1)
        self.assertEqual(chat.count('lazilyAddSubItem(21831,'), 1)
        self.assertIn('!noforwardsOrPaidMedia', chat)
        self.assertIn('if (ventryTap != 0)', chat)
        self.assertIn('if (ventrySwipe != 0 && message != null && ventryToolsAvailable(message))', chat)
        self.assertIn('ventryOpenTools(message, ventrySwipe);\n                        } else if (', chat)
        self.assertIn('doubleTap ? TAP : SWIPE, 7, 0', SRC)
        self.assertIn('ventryPreset != 0 && chatTheme == null', chat)
        self.assertIn('themeDelegate.updateCompactResources()', chat)
        self.assertNotIn('setChatTheme(', chat)
        self.assertIn('key == Theme.key_chat_outBubbleGradientAnimated) return 0;', SRC)

    def test_native_dispatch_with_and_without_opt_in(self):
        source = actions.chat(CHAT).replace(actions.TOOLS, 'Probe')
        before_tap = source.index('            if (view instanceof ChatMessageCell &&')
        tap = source.index('        public void onDoubleTap(')
        swipe = source.index('                        final boolean allowReplyOnOpenTopic')
        end = source.index('            final boolean own = ')
        java_probe('''
class Probe {
    static int action;
    static class View {}
    static class MessageObject {}
    static class ChatMessageCell extends View {
        boolean widget;
        MessageObject message = new MessageObject();
        boolean isWidgetPress() { return widget; }
        MessageObject getPrimaryMessageObject(){ return message; }
    }
    final int currentAccount = 1;
    boolean eligible = true;
    int replies, reactions, called;
    static int gesture(int account, boolean isTap) { return action; }
    boolean ventryToolsAvailable(MessageObject message) { return eligible; }
    boolean canSendMessageToTopic(MessageObject message) { return true; }
    void ventryOpenTools(MessageObject m, int option) { if (eligible) called = option; }
    boolean hasDoubleTap(View view) {
''' + source[before_tap:tap] + '''
        return true;
    }
''' + source[tap:swipe] + '''
        ++reactions;
    }
    void swipe(MessageObject message) {
''' + source[swipe:end] + '''
            true) ++replies;
    }
    public static void main(String[] args) {
        for (action = 0; action <= 7; action++) {
            Probe p = new Probe();
            ChatMessageCell view = new ChatMessageCell();
            view.widget = true;
            assert !p.hasDoubleTap(view);
            view.widget = false;
            assert p.hasDoubleTap(view);
            p.onDoubleTap(view, 1, 0, 0);
            assert p.called == action;
            assert p.reactions == (action == 0 ? 1 : 0);
            p.called = 0;
            p.swipe(view.message);
            assert p.called == action;
            assert p.replies == (action == 0 ? 1 : 0);
            if (action == 0) continue;
            p.eligible = false;
            p.called = 0;
            assert !p.hasDoubleTap(view);
            p.onDoubleTap(view, 1, 0, 0);
            assert p.called == 0 && p.reactions == 0;
            p.swipe(view.message);
            assert p.called == 0 && p.replies == 1;
            p.eligible = true;
            view.message = null;
            assert !p.hasDoubleTap(view);
            assert !p.hasDoubleTap(new View());
        }
    }
}
''')

    def test_anchor_drift_never_partially_writes(self):
        for line in CHAT_ANCHORS:
            with self.subTest(line=line):
                with self.assertRaises(ValueError):
                    actions.chat(CHAT.replace(line, ''))
                with self.assertRaises(ValueError):
                    actions.chat(CHAT + line)
        with self.assertRaises(ValueError):
            actions.chat(actions.chat(CHAT))
        with tempfile.TemporaryDirectory() as work:
            target = Path(work) / actions.JAVA
            (target / 'ui').mkdir(parents=True)
            (target / 'messenger').mkdir()
            c, m = target / 'ui/ChatActivity.java', target / 'messenger/MessagesController.java'
            c.write_text(CHAT)
            m.write_text('broken')
            with self.assertRaises(ValueError):
                actions.apply(Path(work))
            self.assertEqual(c.read_text(), CHAT)
            self.assertEqual(m.read_text(), 'broken')
            m.write_text(CONTROLLER)
            actions.apply(Path(work))
            self.assertEqual(c.read_text(), actions.chat(CHAT))
            self.assertIn('VentryChatActions.forgetDeleted(currentAccount', m.read_text())
            self.assertIn('VentryChatActions.logout(logoutOwner)', m.read_text())

    def test_insertion_never_sends_or_replaces_drafts(self):
        self.assertIn('chatActivityEnterView.getEditField().length()', actions.METHODS)
        self.assertIn('chatActivityEnterView.replaceWithText(end, 0,', actions.METHODS)
        self.assertIn('!chatActivityEnterView.isEditingMessage()', actions.METHODS)
        self.assertIn('!chatActivityEnterView.hasAudioToSend()', actions.METHODS)
        self.assertIn('fresh(data) && bridge.writable()', SRC)
        for token in ('sendMessage(', 'sendRequest(', 'setFieldText(', 'setTextAndSend(',
                      'SendMessagesHelper', 'addToClipboard(', 'ACTION_SEND', 'ACTION_VIEW'):
            self.assertNotIn(token, SRC + actions.METHODS)

    def test_bookmark_privacy_and_stale_state(self):
        for guard in ('vault.contains(id)', 'secret.contains(id)', 'dialogs.contains(did)', '!hidden(did)',
                      '!DialogObject.isEncryptedDialog(did)', 'owner <= 0', 'account == UserConfig.selectedAccount',
                      '!visibility.hidden(m.getFromChatId())', 'streamerMode(c, owner)', 'm.isSecretMedia()',
                      'SharedConfig.isWaitingForPasscodeEnter', 'SharedConfig.appLocked', 'm.isRestrictedMessage',
                      'visibility.safeForward(m)', '!VentrySettings.hideReplyPreview', 'source.saved_from_peer',
                      'm.hasMediaSpoilers()', '!m.isEphemeral()', '!m.messageOwner.noforwards',
                      'm.canForwardMessage()', '!mc.isPeerNoForwards(did)', 'Port120.owner(account) == owner'):
            self.assertIn(guard, SRC)
        self.assertIn('messagesDict[0].get(message.getId()) == message', actions.METHODS)
        self.assertIn('message.getId() == originalId', actions.METHODS)
        self.assertIn('!makuRejectAlbum', actions.METHODS)
        self.assertIn('dialog_id == dialog && getUserConfig().getClientUserId() == owner', actions.METHODS)
        marks = SRC[SRC.index('    private void mark()'):SRC.index('    public static synchronized void logout')]
        for item in ('messageText', '.messageOwner.message', '.caption', '.getFileName('):
            self.assertNotIn(item, marks)
        self.assertIn('if (!current() || index < -1', SRC)
        self.assertIn('data.size() && data.current()', marks)
        self.assertIn('if (fresh(data) && accessible(row)) go(', marks)
        self.assertIn('chat.scrollToMessageId(mid, 0, true, 0, true, 0)', SRC)
        self.assertIn('FLAG_SECURE', SRC)

    def test_translation_rejects_replaced_or_edited_text_and_changed_consent(self):
        actual = SRC[SRC.index('    private void menu()'):SRC.index('    private static int limit(')]
        # Run the real callbacks with the menu and external sharing confirmation held apart.
        java_probe('''
class Probe {
    static final int TYPE_TEXT = 1;
    static class MessageObject { static int TYPE_TEXT = 1; }
    static class Body {String message="a"; int edit_date=2; Object rich_message; List<Object> entities;}
    static class Message {Body messageOwner=new Body(); boolean translated; int type=1; String messageText="a";}
    static class TextUtils {
        static boolean isEmpty(String s){return s==null||s.isEmpty();}
        static boolean equals(String a, String b){return a.equals(b);}
    }
    static class Intent { static String ACTION_PROCESS_TEXT="", EXTRA_PROCESS_TEXT="", EXTRA_PROCESS_TEXT_READONLY="";
        Intent(String key){} Intent setType(String s){return this;} Intent putExtra(String k,Object v){return this;}
        static Intent createChooser(Intent i,String t){return i;} }
    static class ActivityNotFoundException extends RuntimeException {}
    static String[] LANGUAGES={"ru","en"};
    int provider, sent; boolean live=true;
    int prefs=0, PROVIDER=1, LANGUAGE=2;
    Message message=new Message();
    long peer;
    Probe bridge=this, activity=this;
    Runnable chooseTranslation, approve;
    int number(int p,int key,int max,int fallback){return key==PROVIDER?provider:0;}
    void additionalActions(List<String> labels,List<Runnable> items) {}
    void parallelText(Object source,int edited,String text,int provider,int target,Runnable nativeSheet){nativeSheet.run();}
    void mark(){} void templates(){} void bookmarks(){} void folders(){} void chooseTheme(long peer){}
    boolean writable(){return false;} boolean valid(){return live;}
    String tr(String a,String b){return a;} void toast(String text){}
    void choose(String t,List<String> items,java.util.function.IntConsumer callback){chooseTranslation=()->callback.accept(1);}
    void confirm(String a,String b,String c,Runnable next){approve=next;}
    void translate(String lang,String text){sent++;}
    void startActivity(Intent i){sent++;}
    static class Spoiler {}
''' + actual.replace('org.telegram.tgnet.TLRPC.TL_messageEntitySpoiler','Spoiler') + '''
    public static void main(String[] args) {
        for(int provider=0;provider<=1;provider++) for(int step=0;step<=provider;step++) for(int event=0;event<7;event++) {
            Probe p=new Probe();p.provider=provider;p.menu();
            if(step==1) p.chooseTranslation.run();
            switch(event){
                case 1 -> p.message.messageOwner=new Body();
                case 2 -> p.message.messageOwner.edit_date++;
                case 3 -> p.message.messageText=p.message.messageOwner.message="b";
                case 4 -> p.provider=1-provider;
                case 5 -> p.live=false;
                case 6 -> p.message.messageOwner.entities=List.of(new Spoiler());
            }
            if(step==0) p.chooseTranslation.run();
            if(p.approve!=null&&p.live) p.approve.run();
            assert p.sent==(event==0 ? 1 : 0) : provider+" "+step+" "+event;
        }
    }
}
''')

    def test_translation_requires_explicit_choice(self):
        self.assertIn('TranslateAlert2.showAlert', actions.METHODS)
        self.assertIn('TL_messageEntitySpoiler', SRC)
        self.assertIn('message.messageOwner.message.length() <= 4096', SRC)
        translation = SRC[SRC.index('    private void translate('):SRC.index('    private static int limit(')]
        self.assertLess(translation.index('bridge.translate('), translation.index('confirm('))
        self.assertLess(translation.index('confirm('), translation.index('Intent.ACTION_PROCESS_TEXT'))
        self.assertIn('text.equals(message.messageOwner.message)', SRC)
        self.assertEqual(translation.count('!sameTranslation(source, edited, text, provider)'), 2)
        self.assertIn('Intent.EXTRA_PROCESS_TEXT_READONLY, true', translation)
        self.assertIn('Intent.createChooser(', translation)
        self.assertEqual(SRC.count('startActivity('), 1)
        self.assertNotIn('https://', SRC)


if __name__ == '__main__':
    unittest.main()
