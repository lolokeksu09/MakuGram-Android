"""Install the optional own-message scan after the pinned history overlay."""
from pathlib import Path

JAVA = Path('TMessagesProj/src/main/java/org/telegram')


def once(text, anchor, replacement):
    if text.count(anchor) != 1:
        raise ValueError(f'own120: expected a unique anchor: {anchor[:96]}')
    return text.replace(anchor, replacement)


def chat(text):
    # Reuse the native, account-scoped eligibility and lifecycle predicates from the loaded-only action.
    a = '                && dialog_id == -currentChat.id && !ChatObject.isNotInChat(currentChat)'
    text = once(text, a, a + '''
                && !currentChat.noforwards && !getMessagesController().isFrozen()
                && !org.telegram.makugram.MakuDialogs.isSecret(currentAccount, dialog_id)
                && !org.telegram.makugram.MakuSettings.streamerForAccount(getContext(), currentAccount)''')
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


def controller(text):
    a = '    protected void processNewChannelDifferenceParams(int pts, int pts_count, long channelId) {'
    if 'if (cacheOnly) {\n            return;\n        }' not in text or 'makuOwnHistoryPts' in text:
        raise ValueError('own120: cache-only or PTS path changed')
    return once(text, a, '''    /** Same request callback queue as the native channel deletion handler. */
    public void makuOwnHistoryPts(long owner, long channelId, TLRPC.TL_messages_affectedMessages result) {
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
    return once(text, matches[0], '''                label(tr("В обычной супергруппе можно выбрать загруженные сообщения или поиск на сервере за период. До 1000 своих сообщений за подтверждение. Альбомы, закреплённые и защищённые сообщения исключены. Удаление для всех необратимо.",
                        "In an ordinary supergroup, choose loaded messages or search Telegram by date. Up to 1000 of your messages per confirmation. Albums, pinned and protected messages are excluded. Deletion for everyone is irreversible."), false);''')


def apply(root):
    outputs = {}
    for path, transform in (('ui/ChatActivity.java', chat),
                            ('messenger/MessagesController.java', controller),
                            ('makugram/MakuSettingsActivity.java', settings)):
        target = Path(root) / JAVA / path
        outputs[target] = transform(target.read_text(encoding='utf-8'))
    for target, content in outputs.items():
        target.write_text(content, encoding='utf-8')
