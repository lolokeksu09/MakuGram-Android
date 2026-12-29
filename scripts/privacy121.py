# SPDX-License-Identifier: GPL-3.0-only
"""Privacy at the Android presentation boundary. Never edit Telegram's shared lists or send state."""
import re
from pathlib import Path

JAVA = Path("TMessagesProj/src/main/java/org/telegram")
D = 'org.telegram.makugram.MakuDialogs.'
S = 'org.telegram.makugram.MakuSettings.'


def replace(text, old, new, count=1):
    if text.count(old) != count:
        raise ValueError(f'Privacy overlay expected {count} occurrence(s) of {old[:90]}, got {text.count(old)}')
    return text.replace(old, new)


def gate(text, anchor, did):
    return replace(text, anchor, anchor + '\n        if (!' + D + 'allowOpen(this, currentAccount, ' + did + ')) return false;')


def chat(text):
    # Check before Telegram starts loading data or applying a bot/voice-chat deep link.
    anchor = '    public boolean onFragmentCreate() {\n        joinForNews ='
    text = replace(text, anchor, '''    public boolean onFragmentCreate() {
        final long makuChatId = arguments.getLong("chat_id", 0);
        if (!org.telegram.makugram.MakuDialogs.allowOpen(this, currentAccount,
                makuChatId != 0 ? -makuChatId : arguments.getLong("user_id", 0))) return false;
        joinForNews =''')
    anchor = '        flagSecure = new FlagSecureReason(getParentActivity().getWindow(), () ->'
    text = replace(text, anchor, anchor + '\n            ' + D + 'isSecret(currentAccount, dialog_id) ||')
    anchor = '    public void onResume() {\n        super.onResume();'
    return replace(text, anchor, anchor + '''
        if (!org.telegram.makugram.MakuDialogs.canStay(this, currentAccount, dialog_id)) {
            if (fragmentView != null) fragmentView.setVisibility(View.INVISIBLE);
            AndroidUtilities.runOnUIThread(() -> {
                if (!isPaused() && !org.telegram.makugram.MakuDialogs.canStay(this, currentAccount, dialog_id))
                    finishFragment(false);
            });
            return;
        }''')


def launch(text):
    anchor = '    protected void onPause() {\n        super.onPause();'
    return replace(text, anchor, anchor + '\n        ' + D + 'lockFolders();')


def profile(text):
    return gate(text, '    public boolean onFragmentCreate() {\n        userId = arguments.getLong("user_id", 0);\n        chatId = arguments.getLong("chat_id", 0);',
                'userId != 0 ? userId : -chatId')


def topics(text):
    return gate(text, '    public boolean onFragmentCreate() {', '-chatId')


def dialogs(text):
    return gate(text, '            communityId = arguments.getLong("community_id", 0);', '-communityId')


def dialog_rows(text):
    # The selection, forwarding and community modes share this local projection.
    text = replace(text, '        if (makuProjectionScope()) {\n            final java.util.Set<String> makuSecret =',
                  '        if (array != null) {\n            final java.util.Set<String> makuSecret =')
    text = replace(text, 'if (userId == selfId || messagesController.dialogs_dict.get(userId) != null) {',
                   'if (userId == selfId || messagesController.dialogs_dict.get(userId) != null || ' + D + 'isSecret(currentAccount, userId)) {')
    text = replace(text, '(parentFragment.replyChannelDirect != 0 || parentFragment.replyMessageAuthor != 0)) {',
                   '(parentFragment.replyChannelDirect != 0 || parentFragment.replyMessageAuthor != 0)\n                && !' +
                   D + 'isSecret(currentAccount, parentFragment.replyChannelDirect != 0 ? parentFragment.replyChannelDirect : parentFragment.replyMessageAuthor)) {')
    return replace(text, 'dialogsType == DialogsActivity.DIALOGS_TYPE_FORWARD && parentFragment.forwardOriginalChannel != 0) {\n            itemInternals',
                   'dialogsType == DialogsActivity.DIALOGS_TYPE_FORWARD && parentFragment.forwardOriginalChannel != 0\n                && !' +
                   D + 'isSecret(currentAccount, parentFragment.forwardOriginalChannel)) {\n            itemInternals')


def dialog_search(text):
    text = replace(text, '    private boolean filter(Object obj) {\n        if (dialogsType == DialogsActivity.DIALOGS_TYPE_DEFAULT) {',
                  '    private boolean filter(Object obj) {\n        {')
    text = replace(text, '    private static java.util.List<TLRPC.TL_topPeer> makuHints(int account) {',
                   '    public static java.util.List<TLRPC.TL_topPeer> makuHints(int account) {')
    return replace(text, '        return !org.telegram.makugram.MakuSettings.rejectSearch(mContext, currentAccount, msg);',
                   '        return msg != null && !' + D + 'isSecret(currentAccount, msg.getDialogId())\n                && !' +
                   S + 'rejectSearch(mContext, currentAccount, msg);')


def search_helper(text):
    for peer, did in [('user','user.id'),('chat','-chat.id')]:
        text = replace(text, '|| !filter(' + peer + ')) {',
                       '|| !filter(' + peer + ') || ' + D + 'isSecret(currentAccount, ' + did + ')) {', 2)
    text = replace(text, 'if (user.phone != null && user.phone.startsWith(phone)) {',
                   'if (user.phone != null && user.phone.startsWith(phone) && !' + D + 'isSecret(currentAccount, user.id)) {')
    anchor = '    public ArrayList<Object> getPhoneSearch() {'
    return replace(text, anchor, anchor + '\n        if (' + S +
                   'streamerForAccount(org.telegram.messenger.ApplicationLoader.applicationContext, currentAccount)) return new ArrayList<>();')


def local_search(text):
    anchor = '            final ArrayList<TLRPC.TL_contact> contactsCopy = new ArrayList<>(ContactsController.getInstance(currentAccount).contacts);'
    return replace(text, anchor, anchor + '''
            final java.util.Set<String> makuPrivate = org.telegram.makugram.MakuDialogs.secretIds(currentAccount);
            if (!makuPrivate.isEmpty()) contactsCopy.removeIf(c -> makuPrivate.contains(Long.toString(c.user_id)));''')


def contacts(text):
    # Count, bind, enabled state and click must all resolve the identical visible section.
    pattern = r'usersSectionsDict.get\(sortedUsersSectionsArray.get\(section[^;]*\)\)'
    text, count = re.subn(pattern, lambda m: 'makuContacts(' + m.group(0) + ')', text)
    if count != 9:
        raise ValueError('Unexpected ContactsAdapter section count ' + str(count))
    anchor = '    private ArrayList<TLRPC.TL_contact> onlineContacts;'
    text = replace(text, anchor, anchor + '''
    private ArrayList<TLRPC.TL_contact> makuContacts(ArrayList<TLRPC.TL_contact> rows) {
        if (rows == null || rows.isEmpty()) return rows;
        java.util.Set<String> privateIds = org.telegram.makugram.MakuDialogs.secretIds(currentAccount);
        if (privateIds.isEmpty()) return rows;
        ArrayList<TLRPC.TL_contact> visible = new ArrayList<>(rows);
        visible.removeIf(c -> privateIds.contains(Long.toString(c.user_id)));
        return visible;
    }''')
    start = text.index('    public Object getItem(int section, int position) {')
    return text[:start] + re.sub(r'\bonlineContacts\b', 'makuContacts(onlineContacts)', text[start:])


def share(text):
    text = replace(text, 'MediaDataController.getInstance(currentAccount).hints.get(position)',
                   'DialogsSearchAdapter.makuHints(currentAccount).get(position)', 2)
    text = replace(text, 'if (recentSearchObject.object instanceof TLRPC.Chat && !ChatObject.canWriteToChat((TLRPC.Chat) recentSearchObject.object)) {',
                   'if (' + D + 'isSecret(currentAccount, recentSearchObject.did) || recentSearchObject.object instanceof TLRPC.Chat && !ChatObject.canWriteToChat((TLRPC.Chat) recentSearchObject.object)) {')
    text = replace(text, '                dialogs.add(dialog);\n                dialogsMap.put(dialog.id, dialog);\n            }\n            ArrayList<TLRPC.Dialog> archivedDialogs',
                   '''                if (!org.telegram.makugram.MakuDialogs.isSecret(currentAccount, dialog.id)) {
                    dialogs.add(dialog);
                    dialogsMap.put(dialog.id, dialog);
                }
            }
            ArrayList<TLRPC.Dialog> archivedDialogs''')
    text = replace(text, '                TLRPC.Dialog dialog = allDialogs.get(a);', '''                TLRPC.Dialog dialog = allDialogs.get(a);
                if (dialog != null && org.telegram.makugram.MakuDialogs.isSecret(currentAccount, dialog.id)) continue;''')
    text = replace(text, '                boolean becomeEmpty = !searchResult.isEmpty() && result.isEmpty();',
                   '                result.removeIf(r -> r instanceof DialogSearchResult && ' + D +
                   'isSecret(currentAccount, ((DialogSearchResult)r).dialog.id));\n                boolean becomeEmpty = !searchResult.isEmpty() && result.isEmpty();')
    anchor = '        if (dialog != null && (cell instanceof ShareDialogCell'
    text = replace(text, anchor, '        if (dialog != null && ' + D + 'isSecret(currentAccount, dialog.id)) return;\n' + anchor)
    return replace(text, '            if (AlertsCreator.checkSlowMode(getContext(), currentAccount, key,',
                   '            if (' + D + 'isSecret(currentAccount, key)) return;\n            if (AlertsCreator.checkSlowMode(getContext(), currentAccount, key,')


def image_receiver(text):
    # Mark only setForUserOrChat. Preserve the mark on reattach and background snapshots,
    # and end it before recycling the receiver for ordinary message photos or video.
    marker = '    private int currentAccount;'
    text = replace(text, marker, marker + '\n    private boolean makuPeerAvatar;')
    end = '    }\n\n    public static File getAvatarLocalFile(int currentAccount, TLObject obj) {'
    text = replace(text, end, '        makuPeerAvatar = object instanceof TLRPC.User || object instanceof TLRPC.Chat;\n' + end)
    for anchor in ('    public void setImageBitmap(Drawable bitmap) {',
                   '    public void setImage(ImageLocation mediaLocation, String mediaFilter, ImageLocation imageLocation, String imageFilter, ImageLocation thumbLocation, String thumbFilter, Drawable thumb, long size, String ext, Object parentObject, int cacheType) {'):
        text = replace(text, anchor, anchor + '\n        makuPeerAvatar = false;')
    for prefix in ('            setImage(temp.mediaLocation,', '        setImage(currentMediaLocation,'):
        line, = [l for l in text.splitlines() if l.startswith(prefix)]
        indent = line[:len(line) - len(line.lstrip())]
        text = replace(text, line, indent + 'boolean makuRestoreAvatar = makuPeerAvatar;\n' + line +
                       '\n' + indent + 'makuPeerAvatar = makuRestoreAvatar;')
    anchor = '    public static class BackgroundThreadDrawHolder {'
    text = replace(text, anchor, anchor + '\n        private boolean makuPeerAvatar;\n        private int makuAvatarAccount;')
    text = replace(text, '        holder.threadIndex = threadIndex;', '''        holder.threadIndex = threadIndex;
        holder.makuPeerAvatar = makuPeerAvatar;
        holder.makuAvatarAccount = currentAccount;''')
    anchor = '    public boolean draw(Canvas canvas, BackgroundThreadDrawHolder backgroundThreadDrawHolder) {'
    return replace(text, anchor, anchor + '''
        if (backgroundThreadDrawHolder == null) {
            if (makuPeerAvatar && isVisible && org.telegram.makugram.StreamerAvatar.draw(canvas, currentAccount, this)) return true;
        } else if (backgroundThreadDrawHolder.makuPeerAvatar) {
            BackgroundThreadDrawHolder snapshot = backgroundThreadDrawHolder;
            if (org.telegram.makugram.MakuSettings.streamerForAccount(ApplicationLoader.applicationContext, snapshot.makuAvatarAccount)) {
                RectF avatarBounds = new RectF(snapshot.imageX, snapshot.imageY, snapshot.imageX + snapshot.imageW, snapshot.imageY + snapshot.imageH);
                if (org.telegram.makugram.StreamerAvatar.draw(canvas, snapshot.makuAvatarAccount, avatarBounds)) return true;
            }
        }''')


def settings(text):
    anchor = '            case STREAMER:\n                boolean storedStreamerInvalid;'
    return replace(text, anchor, '''            case STREAMER:
                instant("streamerShortcut", false, "Показывать переключатель в боковом меню", "Show shortcut in side menu");
                boolean storedStreamerInvalid;''')


def contact_card(text):
    # Mode 2 is non-interactive and concealed for drawing and accessibility alike.
    anchor = '    private int makuAlbumMode() {\n        MessageObject m = currentMessageObject;'
    text = replace(text, anchor, anchor + '''
        if (m != null && m.type == MessageObject.TYPE_CONTACT && org.telegram.makugram.MakuSettings.streamerForAccount(getContext(), m.currentAccount)) return 2;''')
    anchor = '    private boolean makuContentConcealed() {\n        MessageObject m = currentMessageObject;'
    return replace(text, anchor, anchor + '\n        if (m != null && m.type == MessageObject.TYPE_CONTACT && makuAlbumMode() == 2) return true;')


def notifications(text):
    # Legacy popup replies can be requested after the original notification has been replaced.
    marker = '    public boolean hasMessagesToReply() {'
    text = replace(text, marker, '''    private boolean makuSuppressPopups() {
        return org.telegram.makugram.Port120.muted()
                || org.telegram.makugram.MakuSettings.streamerForAccount(ApplicationLoader.applicationContext, currentAccount);
    }

    private void makuFilterPopups(ArrayList<MessageObject> list) {
        if (makuSuppressPopups()) {
            list.clear();
            return;
        }
        java.util.Set<String> hidden = org.telegram.makugram.MakuDialogs.secretIds(currentAccount);
        if (!hidden.isEmpty()) list.removeIf(m -> m != null && hidden.contains(Long.toString(m.getDialogId())));
    }

''' + marker + '''
        if (makuSuppressPopups()) return false;
        final ArrayList<MessageObject> pushMessages = makuPublicPushes();''')
    for batch, destination in [('popupArray', 'popupReplyMessages = popupArray;'),
                               ('popupArrayAdd', 'popupMessages.addAll(0, popupArrayAdd);')]:
        marker = '                    ' + destination
        text = replace(text, marker, f'''                    makuFilterPopups({batch});
                    if ({batch}.isEmpty()) return;
''' + marker)
    marker = '    public void showNotifications() {'
    return replace(text, marker, marker + '''
        AndroidUtilities.runOnUIThread(() -> {
            makuFilterPopups(popupMessages);
            makuFilterPopups(popupReplyMessages);
        });''')


PATCHES = {
    'ui/ChatActivity': chat, 'ui/LaunchActivity': launch, 'ui/ProfileActivity': profile,
    'ui/DialogsActivity': dialogs, 'ui/TopicsFragment': topics, 'ui/Adapters/DialogsAdapter': dialog_rows,
    'ui/Adapters/DialogsSearchAdapter': dialog_search, 'ui/Adapters/ContactsAdapter': contacts,
    'ui/Adapters/SearchAdapter': local_search, 'ui/Adapters/SearchAdapterHelper': search_helper,
    'ui/Components/ShareAlert': share, 'messenger/ImageReceiver': image_receiver,
    'messenger/NotificationsController': notifications,
    'makugram/MakuSettingsActivity': settings, 'ui/Cells/ChatMessageCell': contact_card,
}


def apply(root):
    changes = {}
    for file, patch in PATCHES.items():
        path = Path(root) / JAVA / (file + '.java')
        before = path.read_text(encoding='utf-8')
        if '// MakuGram privacy 1.2.1' in before:
            raise ValueError('Privacy overlay already applied to ' + file)
        changes[path] = patch(before) + '\n// MakuGram privacy 1.2.1\n'
    for path, contents in changes.items():
        path.write_text(contents, encoding='utf-8')
