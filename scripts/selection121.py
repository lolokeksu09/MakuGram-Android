"""Album-aware native forwarding, with confirmation for expanded and no-author sends."""
from selection120 import JAVA, once


def section(text, begin, end, changes):
    first = text.index(begin)
    last = text.index(end, first + len(begin))
    body = text[first:last]
    for old, new in changes:
        body = once(body, old, new)
    return text[:first] + body + text[last:]


ALBUM = '''    private boolean makuWholeExpandedAlbums() {
        java.util.HashSet<Long> seen = new java.util.HashSet<>();
        long previous = 0;
        for (int i = 0; i < selectedMessagesIds[0].size(); i++) {
            MessageObject item = selectedMessagesIds[0].valueAt(i);
            long groupId = item.getGroupId();
            if (groupId != 0) {
                MessageObject.GroupedMessages group = getGroup(groupId);
                if (group == null || group.isDocuments || group.messages.size() < 2
                        || group.messages.size() > 10 || !group.messages.contains(item)) return false;
                if (previous == groupId) continue;
                if (!seen.add(groupId)) return false;
                java.util.HashSet<Integer> ids = new java.util.HashSet<>();
                for (MessageObject part : group.messages) {
                    if (part == null || part.getGroupId() != groupId || !ids.add(part.getId())
                            || selectedMessagesIds[0].get(part.getId()) != part
                            || !org.telegram.makugram.MakuSettings.ordinaryViewerMedia(part)) return false;
                }
            }
            previous = groupId;
        }
        return true;
    }

    private boolean makuCanAddWholeAlbum(MessageObject.GroupedMessages group, int index) {
        int count = makuSelectedCount();
        for (MessageObject member : group.messages) {
            if (selectedMessagesIds[index].indexOfKey(member.getId()) < 0) count++;
        }
        if (count <= MAKU_NATIVE_SELECTION_LIMIT) return true;
        if (index != 0 || count > MAKU_EXPANDED_SELECTION_LIMIT || group.isDocuments
                || group.messages.size() < 2 || group.messages.size() > 10
                || !makuExpandedSelectionValid()) return false;
        for (MessageObject member : group.messages)
            if (!makuEligibleExpandedMessage(member) || !makuForwardItem(member)) return false;
        return true;
    }

    private ArrayList<MessageObject> makuExpandedSnapshot() {
        if (!makuLargeSelection() || !makuExpandedSelectionValid() || !makuWholeExpandedAlbums()
                || actionBar == null || !actionBar.isActionModeShowed() || hasSelectedNoforwardsMessage()) return null;
        ArrayList<MessageObject> result = new ArrayList<>(selectedMessagesIds[0].size());
        for (int i = 0; i < selectedMessagesIds[0].size(); i++) {
            MessageObject item = selectedMessagesIds[0].valueAt(i);
            if (selectedMessagesIds[0].keyAt(i) != item.getId() || !makuForwardItem(item)) return null;
            result.add(item);
        }
        return result;
    }

'''


CHECK_DIRECT = '''        if ((makuLargeSelection() || makuWithoutAuthor)
                && !makuBatchDraftDestination(dids,message,notify,scheduleDate,scheduleRepeatPeriod)) {
            final long owner = makuWithoutAuthor ? expectedOwner : getUserConfig().getClientUserId();
            final ArrayList<MessageObject> chosen = makuWithoutAuthor ? expectedBatch : makuExpandedSnapshot();
            if (chosen == null || currentAccount != fragment.getCurrentAccount()) return false;
            return org.telegram.makugram.SelectionForward.confirm(fragment,dids,owner,chosen,makuWithoutAuthor,
                    message,notify,scheduleDate,scheduleRepeatPeriod,
                    () -> getParentActivity() != null && currentAccount == UserConfig.selectedAccount
                            && owner == getUserConfig().getClientUserId() && forwardingMessage == expected
                            && chosen.equals(!makuWithoutAuthor ? makuExpandedSnapshot() :
                                    expected == null ? makuSelectedForwardSnapshot() :
                                    makuForwardGroupSnapshot(expected,forwardingMessageGroup)),
                    () -> {
                        if (expected != null) {
                            forwardingMessage = null;
                            forwardingMessageGroup = null;
                        } else {
                            clearSelectionMode();
                        }
                    });
        }
'''


def chat(text):
    text = section(text, '    private boolean makuExpandedSelectionContext()',
                   '    private boolean makuExpandedSelectionValid()', [
        ('&& !isPeerNoForwards() && !getMessagesController().isFrozen()', '''&& !isPeerNoForwards() && !getMessagesController().isFrozen()
                && currentAccount == UserConfig.selectedAccount && getUserConfig().getClientUserId() > 0
                && !org.telegram.makugram.MakuDialogs.isSecret(currentAccount,dialog_id)'''),
        ('&& message.contentType == ChatItemType.MESSAGE && message.getGroupId() == 0', '''&& message.contentType == ChatItemType.MESSAGE && !message.deleted && !message.preview && !message.scheduled
                && (message.getGroupId() == 0 || org.telegram.makugram.MakuSettings.ordinaryViewerMedia(message))'''),
        ('&& message.canForwardMessage()', '''&& !message.isRestrictedMessage && !message.isPaid() && !message.isSecretMedia()
                && !message.isPaidSuggestedPostProtected() && !message.hasMediaSpoilers()
                && !message.isEditing() && !message.isSending() && !message.isSendError()
                && !message.isQuickReply() && !message.isStory() && message.messageOwner.ttl_period <= 0
                && message.canForwardMessage()''')])
    text = once(text, '    private boolean makuCanDeleteSelection() {', ALBUM + '    private boolean makuCanDeleteSelection() {')
    text = once(text, 'if (cantDeleteMessagesCount != 0 || !makuExpandedSelectionValid()',
                      'if (cantDeleteMessagesCount != 0 || !makuExpandedSelectionValid() || !makuWholeExpandedAlbums()')
    text = once(text, '            if (!makuCanDeleteSelection()) {',
                      '            if (!makuCanDeleteSelection() || makuExpandedSnapshot() == null) {')
    text = section(text, '    private void addToSelectedMessages(MessageObject messageObject, boolean outside, boolean last)',
                   '    private void updateSelectedMessageReactions()', [
        ('                    for (int a = 0; a < groupedMessages.messages.size(); a++) {\n                        MessageObject message = groupedMessages.messages.get(a);\n                        if (hasUnselected) {',
         '''                    if (hasUnselected && !makuCanAddWholeAlbum(groupedMessages,index)) {
                        makuLargeSelectionNotice();
                        return;
                    }
                    for (int a = 0; a < groupedMessages.messages.size(); a++) {
                        MessageObject message = groupedMessages.messages.get(a);
                        if (hasUnselected) {''')])
    text = section(text, '    private boolean makuForwardContext()', '    private ArrayList<MessageObject> makuForwardGroupSnapshot(', [
        ('&& !getMessagesController().isFrozen()', '''&& !getMessagesController().isFrozen() && currentAccount == UserConfig.selectedAccount
                && !org.telegram.makugram.MakuDialogs.isSecret(currentAccount,dialog_id)'''),
        ('&& !message.isSponsored() && !message.isEphemeral()', '''&& !message.isSponsored() && !message.isEphemeral() && !message.isRestrictedMessage
                && !message.isPaid() && !message.isPaidSuggestedPostProtected() && !message.hasMediaSpoilers()
                && !message.isEditing() && !message.isSending() && !message.isSendError()
                && message.messageOwner.ttl_period <= 0''')])
    text = section(text, '    private ArrayList<MessageObject> makuSelectedForwardSnapshot()',
                   '    private void makuOpenSelectedForward(', [
        ('if (count < 2 || count > (makuExpandedSelectionContext()', '''if (count > MAKU_NATIVE_SELECTION_LIMIT && makuExpandedSnapshot() == null) return null;
        if (count < 1 || count > (makuExpandedSelectionContext()''')])
    text = section(text, '    private void openForward(boolean fromActionBar)', '    public void showBottomOverlayProgress(', [
        ('            if (!makuExpandedSelectionValid()) {', '            if (makuExpandedSnapshot() == null) {'),
        ('        fragment.setDelegate(ChatActivity.this);', '''        if (makuLargeSelection()) {
            final long owner = getUserConfig().getClientUserId();
            final ArrayList<MessageObject> approved = makuExpandedSnapshot();
            if (approved == null) return;
            fragment.setDelegate((picker, keys, note, param, notify, date, repeat, topics) -> {
                if (owner != getUserConfig().getClientUserId() || currentAccount != picker.getCurrentAccount()
                        || !approved.equals(makuExpandedSnapshot())) return false;
                return didSelectDialogs(picker,keys,note,param,notify,date,repeat,topics);
            });
        } else {
            fragment.setDelegate(ChatActivity.this);
        }''')])
    text = section(text, '    private boolean makuDidSelectDialogs(', '        ArrayList<MessageObject> fmessages = new ArrayList<>();', [
        ('|| dids == null || dids.size() != 1 || dids.get(0) == null', '|| dids == null || dids.isEmpty() || dids.get(0) == null'),
        ('''            if (expectedBatch.size() > 1 && !makuBatchDraftDestination(dids, message, notify, scheduleDate, scheduleRepeatPeriod)) {
                android.widget.Toast.makeText(getContext(),
                        "ru".equals(LocaleController.getInstance().getCurrentLocale().getLanguage())
                                ? "Выберите один обычный чат для черновика пересылки" : "Select one ordinary chat for the forwarding draft",
                        android.widget.Toast.LENGTH_SHORT).show();
                return false;
            }
''', ''),
        ('        if ((messagePreviewParams == null && (!fragment.isQuote', CHECK_DIRECT + '        if ((messagePreviewParams == null && (!fragment.isQuote')])
    text = section(text, '    private MessageObject makuSelectableViewerMedia(', '    public int makuViewerSelectionState(', [
        ('|| isPeerNoForwards() || message.messageOwner.noforwards', '''|| isPeerNoForwards() || currentAccount != UserConfig.selectedAccount
                || getMessagesController().isFrozen() || org.telegram.makugram.MakuDialogs.isSecret(currentAccount,dialog_id)
                || message.deleted || message.isRestrictedMessage || message.isPaid() || message.hasMediaSpoilers()
                || message.messageOwner.ttl_period > 0 || message.messageOwner.noforwards'''),
        ('|| loaded.messageOwner.noforwards || !loaded.canForwardMessage()', '''|| loaded.messageOwner.noforwards || !loaded.canForwardMessage()
                || loaded.deleted || loaded.isRestrictedMessage || loaded.isPaid() || loaded.hasMediaSpoilers()
                || loaded.messageOwner.ttl_period > 0 || loaded.isEditing() || loaded.isSending()''')])
    # Allow forwarding a selection while a different eligible item is visible.
    return once(text, 'if (makuViewerSelectionState(current, provider) != 1',
                'if (makuSelectableViewerMedia(current, provider) == null')


def viewer(text):
    text = once(text, 'menuItem.setSubItemShown(maku_gallery_forward_selected, state == 1',
                '''menuItem.setSubItemShown(maku_gallery_forward_selected, parentChatActivity != null && message != null
                && currentEditMode == EDIT_MODE_NONE && imagesArrLocals.isEmpty() && message.currentAccount == currentAccount''')
    return once(text, 'if (messages != null && messages.size() == 1 && videoPlayer != null && videoPlayer.getCurrentPosition() > 1_500L && currentMessageObject != null && currentMessageObject.isVideo()) {',
                '''if (messages != null && messages.size() == 1 && videoPlayer != null && videoPlayer.getCurrentPosition() > 1_500L
                && currentMessageObject != null && currentMessageObject.isVideo()
                && messages.get(0).getDialogId() == currentMessageObject.getDialogId()
                && messages.get(0).getId() == currentMessageObject.getId()) {''')


def sender(text):
    return once(text, 'if (arr.size() == 100 || a == messages.size() - 1 ||',
        '''if (arr.size() == 100 || org.telegram.makugram.SelectionForward.closeBeforeAlbum(messages,a,arr.size())
                        || a == messages.size() - 1 ||''')


def settings(text):
    for old,new in [
        ('Для пакета выберите один обычный чат: откроется штатный черновик.', 'Для одного чата открывается черновик. Пересылка нескольким получателям требует подтверждения.'),
        ('For a batch, choose one ordinary chat to open the native draft.', 'A single chat opens a draft. Multiple recipients require confirmation.'),
        ('В обычном чате можно переслать до 1000 отдельных сообщений в один чат или удалить их с подтверждением, если есть права.', 'Можно выбрать до 1000 сообщений в чате или общих медиа, включая целые фото- и видеоальбомы. Пересылка нескольким получателям и удаление требуют подтверждения и необходимых прав.'),
        ('Forward up to 1000 individual messages to one chat or delete them with confirmation and permission.', 'Select up to 1000 messages in a chat or shared media, including complete photo and video albums. Forwarding to multiple recipients and deletion require confirmation and permissions.'),
        ('Для 2–100 разрешённых медиа', 'Для 1–100 разрешённых медиа'),
        ('For 2–100 eligible media items','For 1–100 eligible media items')]:
        text = once(text,old,new)
    return text


def apply(root):
    for name, operation in [('ui/ChatActivity.java',chat), ('ui/PhotoViewer.java',viewer),
                            ('messenger/SendMessagesHelper.java',sender), ('makugram/MakuSettingsActivity.java',settings)]:
        path = root / JAVA / name
        path.write_text(operation(path.read_text()))
