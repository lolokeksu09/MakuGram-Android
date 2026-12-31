"""Install the optional own-message scan after the pinned history overlay."""
from pathlib import Path

JAVA = Path('TMessagesProj/src/main/java/org/telegram')


def once(text, anchor, replacement):
    if text.count(anchor) != 1:
        raise ValueError(f'own120: expected a unique anchor: {anchor[:96]}')
    return text.replace(anchor, replacement)


def chat(text):
    # Reuse the native, account-scoped eligibility and lifecycle predicates from the loaded-only action.
    begin = text.index('    private boolean makuPeriodDeleteAllowed() {')
    end = text.index('    private boolean makuPeriodDeleteActive(long owner, long dialog) {', begin)
    if 'currentChat.megagroup' not in text[begin:end] or 'quickMassDeleteMyMessages' not in text[begin:end]:
        raise ValueError('own120: missing native scope')
    text = text[:begin] + '''    private boolean makuPeriodDeleteAllowed() {
        return getContext() != null && currentEncryptedChat == null && chatMode == MODE_DEFAULT
                && !isReport() && !isFiltered() && !inPreviewMode && !isInsideContainer
                && !isThreadChat() && !isTopic && threadMessageId == 0 && !isPeerNoForwards()
                && ((currentChat != null && dialog_id == -currentChat.id)
                    || (currentUser != null && dialog_id == currentUser.id))
                && org.telegram.makugram.OwnHistory.supports(getContext(), currentAccount, dialog_id)
                && org.telegram.makugram.MakuSettings.quickMassDeleteMyMessages(getContext(), getUserConfig().getClientUserId());
    }

''' + text[end:]
    start = text.index('    private void makuPeriodDeleteNotice(String message) {')
    end = text.index('    private void createDeleteMessagesAlert(final MessageObject finalSelectedObject, final MessageObject.GroupedMessages finalSelectedGroup) {', start)
    old = text[start:end]
    if old.count('getMessagesController().deleteMessages(batch,null,null,dialog,0,true,MODE_DEFAULT);') != 1:
        raise ValueError('own120: incompatible loaded delete operation')
    return text[:start] + '''    private void makuChooseDeletePeriod() {
        final long owner = getUserConfig().getClientUserId(), dialog = dialog_id;
        if (!makuPeriodDeleteActive(owner, dialog)) return;
        org.telegram.makugram.OwnHistory.choose(this, owner, dialog,
                () -> makuPeriodDeleteActive(owner, dialog),
                (message, start, end) -> makuPeriodDeleteEligible(message, owner, dialog, start, end),
                () -> {
                    ArrayList<MessageObject> loaded = new ArrayList<>();
                    for (int i = 0; i < messagesDict[0].size(); i++) {
                        MessageObject m = messagesDict[0].valueAt(i);
                        if (m != null && m.messageOwner != null && m.getId() == messagesDict[0].keyAt(i)) loaded.add(m);
                    }
                    return loaded;
                },
                id -> messagesDict[0].get(id));
    }

''' + text[end:]


BOUNDED_CACHE = '''    static ArrayList<Integer> makuConfirmedCacheIds(ArrayList<Integer> cached, int confirmedTop) {
        ArrayList<Integer> ids = new ArrayList<>();
        if (confirmedTop <= 0 || confirmedTop == Integer.MAX_VALUE) return ids;
        if (cached != null) {
            for (Integer id : cached) {
                if (id != null && id > 0 && id < confirmedTop) ids.add(id);
            }
        }
        // The server verified this top even if the dialog was not previously cached.
        ids.add(confirmedTop);
        return ids;
    }

'''


BOUNDED_DELETE = '''    /** Confirmed private dialogs only. Keep the same upper bound for every Telegram continuation. */
    public boolean makuDeleteConfirmedDialog(long owner, long did, int confirmedTop,
            java.util.function.BooleanSupplier active, Consumer<Boolean> complete) {
        return makuDeleteConfirmedPage(owner, did, confirmedTop, 0, active, complete);
    }

    private boolean makuDeleteConfirmedPage(long owner, long did, int confirmedTop, int page,
            java.util.function.BooleanSupplier active, Consumer<Boolean> complete) {
        if (owner <= 0 || owner != getUserConfig().getClientUserId() || currentAccount != UserConfig.selectedAccount
                || !DialogObject.isUserDialog(did) || did == owner || UserObject.isService(did)
                || confirmedTop <= 0 || confirmedTop == Integer.MAX_VALUE || page >= 100
                || isFrozen() || !active.getAsBoolean() || getMediaDataController().getDraft(did, 0) != null) return false;
        TLGen_Dialog local = getDialog(did);
        if (local != null && (local.top_message != confirmedTop || local.draft instanceof TLGen_DraftMessage_draftMessage)) return false;
        TLGen_InputPeer peer = getInputPeer(did);
        if (!(peer instanceof TLGen_InputPeer_inputPeerUser) || peer.user_id != did) return false;
        TLMethod_messages_deleteHistory req = new TLMethod_messages_deleteHistory();
        req.peer = peer;
        req.max_id = confirmedTop;
        req.just_clear = false;
        req.revoke = false;
        getConnectionsManager().sendRequest(req, (response, error) -> {
            if (owner != getUserConfig().getClientUserId()) return;
            if (error != null || !(response instanceof TLGen_messages_AffectedHistory)) {
                AndroidUtilities.runOnUIThread(() -> complete.accept(false));
                return;
            }
            TLGen_messages_AffectedHistory result = (TLGen_messages_AffectedHistory) response;
            processNewDifferenceParams(-1, result.pts, -1, result.pts_count);
            if (result.offset > 0) {
                AndroidUtilities.runOnUIThread(() -> {
                    if (!makuDeleteConfirmedPage(owner, did, confirmedTop, page + 1, active, complete))
                        complete.accept(false);
                }, 800L);
                return;
            }
            // Same storage APIs as deleteMessagesRange. Never clear a whole local dialog or pending sends.
            getMessagesStorage().getStorageQueue().postRunnable(() -> {
                if (owner != getUserConfig().getClientUserId()) return;
                ArrayList<Integer> ids = makuConfirmedCacheIds(
                        getMessagesStorage().getCachedMessagesInRange(did, 0, Integer.MAX_VALUE), confirmedTop);
                for (int i = 0; i < ids.size(); i += 512) {
                    if (owner != getUserConfig().getClientUserId()) return;
                    ArrayList<Integer> batch = new ArrayList<>(ids.subList(i, Math.min(i + 512, ids.size())));
                    getMessagesStorage().markMessagesAsDeleted(did, batch, false, false, 0, 0);
                    getMessagesStorage().deletePushMessages(did, batch);
                    AndroidUtilities.runOnUIThread(() -> {
                        if (owner != getUserConfig().getClientUserId()) return;
                        for (int id : batch) {
                            MessageObject object = dialogMessagesByIds.get(id);
                            if (object != null && object.getDialogId() == did) object.deleted = true;
                        }
                        getNotificationCenter().postNotificationName(NotificationCenter.messagesDeleted, batch, 0L, false);
                    });
                }
                if (owner != getUserConfig().getClientUserId()) return;
                getMessagesStorage().updateDialogsWithDeletedMessages(did, 0, ids, null);
                getMessagesStorage().onDeleteQueryComplete(did);
                AndroidUtilities.runOnUIThread(() -> complete.accept(true));
            });
        }, ConnectionsManager.RequestFlagInvokeAfter | ConnectionsManager.RequestFlagFailOnServerErrors);
        return true;
    }

'''


def controller(text):
    a = '    protected void processNewChannelDifferenceParams(int pts, int pts_count, long channelId) {'
    if 'if (cacheOnly) {\n            return;\n        }' not in text or 'makuOwnHistoryPts' in text:
        raise ValueError('own120: cache-only or PTS path changed')
    if 'getMessagesStorage().getCachedMessagesInRange(dialogId, minDate, maxDate)' not in text:
        raise ValueError('own120: missing native range cache API')
    return once(text, a, BOUNDED_CACHE + BOUNDED_DELETE + '''    /** Same request callback queue as the native channel deletion handler. */
    public void makuOwnHistoryPts(long owner, long channelId, TLGen_messages_AffectedMessages result) {
        if (result != null && channelId > 0 && owner > 0 && getUserConfig().getClientUserId() == owner) {
            processNewChannelDifferenceParams(result.pts, result.pts_count, channelId);
        }
    }

''' + a)


def settings(text):
    a = '                label(tr("В меню обычной супергруппы: сегодня, 7 дней, 30 дней или вся загруженная история.'
    matches = [line for line in text.splitlines() if line.startswith(a)]
    if len(matches) != 1:
        raise ValueError('own120: ambiguous settings label')
    return once(text, matches[0], '''                label(tr("В личной переписке или группе можно выбрать загруженные сообщения или поиск на сервере, период и режим «Только медиа». До 1000 своих сообщений за подтверждение. Альбомы, закреплённые и защищённые сообщения исключены. Удаление необратимо.",
                        "In a private chat or group, choose loaded messages or search Telegram by date. You can limit the search to media and files. Up to 1000 of your messages per confirmation. Albums, pinned and protected messages are excluded. Deletion is irreversible."), false);''')


def apply(root):
    outputs = {}
    for path, transform in (('ui/ChatActivity.java', chat),
                            ('messenger/MessagesController.java', controller),
                            ('makugram/MakuSettingsActivity.java', settings)):
        target = Path(root) / JAVA / path
        outputs[target] = transform(target.read_text(encoding='utf-8'))
    for target, content in outputs.items():
        target.write_text(content, encoding='utf-8')
