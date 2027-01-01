"""Large ordinary history selections use Telegram's own permission and confirmation UI."""
from features120 import JAVA, once

DECL = 'public void deleteMessages(ArrayList<Integer> messages, ArrayList<Long> randoms, TLRPC.EncryptedChat encryptedChat, long dialogId, boolean forAll, int mode, boolean cacheOnly, long taskId, TLObject taskRequest, int topicId, boolean movedToScheduled, int movedToScheduledMessageId) {'
GUARD = '''if (finalSelectedObject == null && makuLargeSelection()) {
            makuLargeSelectionNotice();
            return;
        }'''
LARGE = '''if (finalSelectedObject == null && makuLargeSelection()) {
            if (!makuCanDeleteSelection()) {
                makuLargeSelectionNotice();
                return;
            }
            // Native alerts can be asynchronous. Never let a change to the live
            // selection replace the set of messages presented for confirmation.
            final long makuOwner = getUserConfig().getClientUserId();
            final long makuDialog = dialog_id;
            final SparseArray<MessageObject>[] snapshot = new SparseArray[]{
                    selectedMessagesIds[0].clone(), new SparseArray<MessageObject>()};
            AlertsCreator.createDeleteMessagesAlert(this, currentUser, currentChat, null, chatInfo,
                    mergeDialogId, null, snapshot, null, (int) getTopicId(), chatMode, null, () -> {
                        if (makuOwner == getUserConfig().getClientUserId() && dialog_id == makuDialog
                                && getParentActivity() != null && actionBar != null && actionBar.isActionModeShowed()) {
                            clearSelectionMode();
                            updatePinnedMessageView(true);
                        }
                    }, hideDimAfter ? () -> dimBehindView(false) : null, themeDelegate);
            return;
        }'''


def controller(s):
    return once(s, DECL, DECL + '''
        if (taskId == 0 && taskRequest == null && !movedToScheduled && !cacheOnly
                && mode == ChatActivity.MODE_DEFAULT && encryptedChat == null && randoms == null
                && dialogId != 0 && !DialogObject.isEncryptedDialog(dialogId)
                && messages != null && messages.size() > 100 && messages.size() <= 1000
                && org.telegram.ventrygram.Port120.flag(currentAccount,"increaseMessageSelectLimit",true)) {
            java.util.List<ArrayList<Integer>> batches = org.telegram.ventrygram.PortPolicy.deleteBatches(messages);
            if (!batches.isEmpty()) {
                for (ArrayList<Integer> batch : batches) {
                    deleteMessages(batch, null, null, dialogId, topicId, forAll, mode);
                }
                return;
            }
        }''')


def chat(s):
    s = once(s, 'id != -1 && id != forward) {', 'id != -1 && id != forward && id != delete && id != MAKU_BAN_AUTHORS) {')
    s = once(s, '|| selectedMessagesIds[1].size() != 0 || makuLargeSelection()',
             '|| selectedMessagesIds[1].size() != 0 || (makuLargeSelection() && !makuExpandedSelectionValid())')
    s = once(s, 'if (deleteItem != null) deleteItem.setVisibility(View.GONE);',
             'if (deleteItem != null) deleteItem.setVisibility(makuCanDeleteSelection() ? View.VISIBLE : View.GONE);')
    a = '    private void makuLargeSelectionNotice() {'
    s = once(s, a, '''    private boolean makuCanDeleteSelection() {
        if (cantDeleteMessagesCount != 0 || !makuExpandedSelectionValid()
                || currentAccount != UserConfig.selectedAccount || getUserConfig().getClientUserId() <= 0
                || getParentActivity() == null || isPaused()) return false;
        for (int i = 0; i < selectedMessagesIds[0].size(); ++i) {
            MessageObject item = selectedMessagesIds[0].valueAt(i);
            if (item.deleted || item.getId() != selectedMessagesIds[0].keyAt(i)
                    || !item.canDeleteMessage(false, currentChat)) return false;
        }
        return true;
    }

''' + a)
    s = once(s, GUARD, LARGE)
    s = once(s, 'Свыше 100: только пересылка обычных сообщений в один чат. Сократите выделение для других действий.',
             'Сократите выделение до 100 для этого действия или проверьте права на сообщения.')
    return once(s, 'Above 100: forward ordinary messages to one chat only. Reduce selection for other actions.',
                'Reduce the selection to 100 for this action or check message permissions.')


def apply(root):
    for name, patch in [('messenger/MessagesController',controller),('ui/ChatActivity',chat)]:
        path = root / JAVA / (name+'.java')
        path.write_text(patch(path.read_text(encoding='utf-8')), encoding='utf-8')
