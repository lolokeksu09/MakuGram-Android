"""Large, explicitly confirmed native media selections. No new transport."""
from pathlib import Path

JAVA = Path('TMessagesProj/src/main/java/org/telegram')
BATCH_START = '    public ArrayList<MessageObject> makuViewerForwardSelection(MessageObject current, PhotoViewer.PhotoViewerProvider provider) {'
BATCH_END = '    public boolean makuToggleViewerSelection(MessageObject message, PhotoViewer.PhotoViewerProvider provider, boolean select) {'
BATCH_LIMIT = '        if (count < 2 || count > 100) return null;'
OPEN = '                    if (batch != null) showShareAlert(batch);'
LIMIT = '''                if (selectedFiles[0].size() + selectedFiles[1].size() >= 100) {
                    return;
                }
                selectedFiles[loadIndex].put(message.getId(), message);'''
DELETE = '''            AlertsCreator.createDeleteMessagesAlert(profileActivity, currentUser, currentChat, currentEncryptedChat, null, mergeDialogId, null, selectedFiles, null, 0, 0, null, () -> {'''
CLICK = '    public void onActionBarItemClick(View v, int id) {'
DELEGATE = '''            DialogsActivity fragment = new DialogsActivity(args);
            fragment.setDelegate((fragment1, dids, message, param, notify, scheduleDate, scheduleRepeatPeriod, topicsFragment) -> {
                ArrayList<MessageObject> fmessages = new ArrayList<>();'''


def once(text, anchor, replacement):
    if text.count(anchor) != 1:
        raise ValueError('Unexpected selection anchor: ' + anchor[:85])
    return text.replace(anchor, replacement, 1)


def chat(text):
    if text.count(BATCH_START) != 1 or text.count(BATCH_END) != 1:
        raise ValueError('Viewer selection snapshot missing')
    start = text.index(BATCH_START)
    end = text.index(BATCH_END, start)
    body = once(text[start:end], BATCH_LIMIT, '''        if (count < 1 || count > MAKU_EXPANDED_SELECTION_LIMIT
                || (count > MAKU_NATIVE_SELECTION_LIMIT && !makuExpandedSelectionValid())) return null;''')
    return text[:start] + body + '''
    public void makuForwardLargeViewerBatch(MessageObject current, PhotoViewer.PhotoViewerProvider provider,
            ArrayList<MessageObject> expected, long owner) {
        if (isPaused() || !isLastFragment() || owner <= 0 || currentAccount != UserConfig.selectedAccount
                || owner != getUserConfig().getClientUserId() || expected == null || expected.size() <= 100
                || !expected.equals(makuViewerForwardSelection(current, provider))) return;
        makuOpenSelectedForward(false);
    }

''' + text[end:]


def viewer(text):
    return once(text, OPEN, '''                    if (batch != null && batch.size() <= 100) showShareAlert(batch);
                    else if (batch != null) {
                        final ChatActivity origin = parentChatActivity;
                        final MessageObject media = currentMessageObject;
                        final PhotoViewerProvider source = placeProvider;
                        final long owner = origin.getUserConfig().getClientUserId();
                        final boolean ruLarge = "ru".equals(LocaleController.getInstance().getCurrentLocale().getLanguage());
                        showAlertDialog(new AlertDialog.Builder(parentActivity)
                                .setTitle((ruLarge ? "Выбрано медиа: " : "Media selected: ") + batch.size())
                                .setMessage(ruLarge ? "Закрыть просмотр и выбрать получателей для пересылки?" :
                                        "Close the viewer and choose recipients for these items?")
                                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                                .setPositiveButton(LocaleController.getString(R.string.Forward), (di, which) -> {
                                    if (!isVisible || parentChatActivity != origin || currentMessageObject != media
                                            || placeProvider != source || currentEditMode != EDIT_MODE_NONE
                                            || !batch.equals(origin.makuViewerForwardSelection(media,source))) return;
                                    closePhoto(false, false);
                                    AndroidUtilities.runOnUIThread(() -> {
                                        if (!isVisibleOrAnimating)
                                            origin.makuForwardLargeViewerBatch(media, source, batch, owner);
                                    });
                                }));
                    }''')


MEDIA_HELPERS = '''
    private boolean makuMediaScope() {
        if (profileActivity == null || profileActivity.getParentActivity() == null || !isActionModeShowed
                || scrollSlidingTextTabStrip == null || searching || searchWas || topicId != 0
                || dialog_id == 0 || selectedFiles[1].size() != 0 || DialogObject.isEncryptedDialog(dialog_id)
                || profileActivity.getCurrentAccount() != UserConfig.selectedAccount
                || profileActivity.getMessagesController().isFrozen()
                || profileActivity.getMessagesController().isPeerNoForwards(dialog_id)
                || org.telegram.makugram.MakuDialogs.isSecret(profileActivity.getCurrentAccount(),dialog_id)) return false;
        int tab = getSelectedTab();
        long owner = profileActivity.getUserConfig().getClientUserId();
        if (dialog_id < 0) {
            TLGen_Chat group = profileActivity.getMessagesController().getChat(-dialog_id);
            if (group == null || ChatObject.isNotInChat(group) || ChatObject.isForum(group)
                    || ChatObject.isMonoForum(group)) return false;
        }
        return tab >= TAB_PHOTOVIDEO && tab <= TAB_GIF && owner > 0 && dialog_id != owner
                && dialog_id != 777000L && dialog_id != 489000L && dialog_id != 489001L
                && org.telegram.makugram.MakuSettings.increaseMessageSelectLimit(getContext(),owner);
    }

    private boolean makuLoadedMedia(MessageObject media, boolean deleting) {
        int acc = profileActivity.getCurrentAccount();
        if (media == null || media.messageOwner == null || media.currentAccount != acc || media.deleted
                || media.getDialogId() != dialog_id || media.getId() <= 0
                || (media.getGroupId() != 0 && !org.telegram.makugram.MakuSettings.ordinaryViewerMedia(media))
                || media.contentType != org.telegram.ui.Cells.Messages.ChatItemType.MESSAGE || media.preview || media.scheduled || media.isQuickReply()
                || media.isSecretMedia() || media.isEphemeral() || media.isPaid() || media.isSponsored()
                || media.isStory() || media.isSending() || media.isEditing() || media.isSendError()
                || media.isRestrictedMessage || media.messageOwner.noforwards || !media.canForwardMessage()
                || media.isHiddenSensitive() || media.hasMediaSpoilers() || media.hasRevealedExtendedMedia()
                || media.isPaidSuggestedPostProtected() || media.messageOwner.ttl_period > 0
                || (media.messageOwner.action != null && !(media.messageOwner.action instanceof TLGen_MessageAction_messageActionEmpty))
                || !(media.type == MessageObject.TYPE_PHOTO || media.type == MessageObject.TYPE_VIDEO
                    || media.type == MessageObject.TYPE_FILE || media.type == MessageObject.TYPE_MUSIC
                    || media.type == MessageObject.TYPE_GIF || media.type == MessageObject.TYPE_VOICE
                    || media.type == MessageObject.TYPE_ROUND_VIDEO || media.type == MessageObject.TYPE_TEXT)
                || (deleting && !media.canDeleteMessage(false,dialog_id < 0 ?
                        profileActivity.getMessagesController().getChat(-dialog_id) : null))) return false;
        boolean loaded = false;
        for (int i = TAB_PHOTOVIDEO; i <= TAB_GIF; i++)
            if (sharedMediaData[i] != null && sharedMediaData[i].messagesDict[0].get(media.getId()) == media) {
                loaded = true;
                break;
            }
        return loaded && !org.telegram.makugram.MakuSettings.shouldConcealMessage(getContext(),acc,media)
                && !org.telegram.makugram.MakuSettings.isFullyHiddenIncomingMessage(getContext(),acc,media)
                && !org.telegram.makugram.MakuSettings.hideOrdinaryHistoryMessage(getContext(),acc,dialog_id < 0,media);
    }

    private ArrayList<MessageObject> makuSharedSelection(boolean deleting, boolean complete) {
        int count = selectedFiles[0].size();
        if (count < 100 || count > 1000 || !makuMediaScope() || (deleting && cantDeleteMessagesCount != 0)) return null;
        ArrayList<MessageObject> result = new ArrayList<>(count);
        for (int i=0;i<count;i++) {
            MessageObject media = selectedFiles[0].valueAt(i);
            if (!makuLoadedMedia(media,deleting) || media.getId() != selectedFiles[0].keyAt(i)) return null;
            result.add(media);
        }
        SharedMediaData photos = sharedMediaData[TAB_PHOTOVIDEO];
        if (complete && !org.telegram.makugram.SelectionForward.wholeAlbums(result,photos.messages,
                photos.filterType == FILTER_PHOTOS_AND_VIDEOS && !photos.isFrozen && !photos.loadingAfterFastScroll,
                photos.startReached,photos.endReached[0])) return null;
        return result;
    }

    private boolean makuCanExtendMedia(MessageObject message) {
        int count = selectedFiles[0].size();
        return count >= 100 && count < 1000 && makuMediaScope() && makuLoadedMedia(message,false)
                && (count > 100 || makuSharedSelection(false,false) != null);
    }

    private boolean makuSameMediaSelection(ArrayList<MessageObject> approved, long owner, boolean deleting) {
        if (approved == null || profileActivity == null || owner != profileActivity.getUserConfig().getClientUserId()) return false;
        ArrayList<MessageObject> current = makuSharedSelection(deleting,true);
        if (current == null || current.size() != approved.size()) return false;
        for (int i=0;i<approved.size();i++) if (current.get(i) != approved.get(i)) return false;
        return true;
    }

    public void onActionBarItemClick(View v, int id) {
        if (selectedFiles[0].size() + selectedFiles[1].size() <= 100) {
            makuMediaAction(v,id,null,0L);
            return;
        }
        if (id == -1) { closeActionMode(); return; }
        boolean deleting = id == delete;
        boolean ru = "ru".equals(LocaleController.getInstance().getCurrentLocale().getLanguage());
        final ArrayList<MessageObject> snapshot = makuSharedSelection(deleting,true);
        if (snapshot == null || (id != forward && !deleting)) {
            android.widget.Toast.makeText(getContext(),ru ? "Выберите альбомы целиком или сократите выбор до 100" :
                    "Select complete albums or reduce selection to 100", android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        final long owner = profileActivity.getUserConfig().getClientUserId();
        if (profileActivity.isPaused()) return;
        profileActivity.showDialog(new AlertDialog.Builder(getContext(),resourcesProvider)
                .setTitle((ru ? "Выбрано сообщений: " : "Selected messages: ") + snapshot.size())
                .setMessage(deleting ? (ru ? "Перейти к удалению? Удалённые сообщения нельзя восстановить." :
                        "Continue to deletion? Deleted messages cannot be restored.") :
                        (ru ? "Выберите чаты для пересылки." : "Choose chats for forwarding."))
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .setPositiveButton(LocaleController.getString(R.string.OK), (dialog,which) -> AndroidUtilities.runOnUIThread(() -> {
                    if (makuSameMediaSelection(snapshot,owner,deleting) && !profileActivity.isPaused())
                        makuMediaAction(v,id,snapshot,owner);
                })).create());
    }

    private void makuMediaAction(View v, int id, final ArrayList<MessageObject> makuConfirmedSelection, final long makuOwner) {'''


def shared(text):
    if 'private boolean makuMediaScope()' in text:
        raise ValueError('Extended media selection already applied')
    # The separate 100-item limit in the bot/story editor must remain intact.
    text = once(text, LIMIT, LIMIT.replace('>= 100)', '>= 100 && !makuCanExtendMedia(message))'))
    text = once(text, CLICK, MEDIA_HELPERS)
    text = once(text, DELETE, """            // Native confirmation can be asynchronous. Only pass the approved IDs.
            final SparseArray<MessageObject>[] makuDeleteFiles;
            if (makuConfirmedSelection == null) {
                makuDeleteFiles = selectedFiles;
            } else {
                if (!makuSameMediaSelection(makuConfirmedSelection,makuOwner,true)) return;
                makuDeleteFiles = new SparseArray[]{selectedFiles[0].clone(),new SparseArray<MessageObject>()};
            }
            AlertsCreator.createDeleteMessagesAlert(profileActivity, currentUser, currentChat, currentEncryptedChat, null, mergeDialogId, null, makuDeleteFiles, null, 0, 0, null, () -> {
                if (makuConfirmedSelection != null && profileActivity != null
                        && makuOwner == profileActivity.getUserConfig().getClientUserId()) closeActionMode(false);""")
    return once(text, DELEGATE, '''            if (makuConfirmedSelection != null) {
                args.putInt("messagesCount",makuConfirmedSelection.size());
                args.putBoolean("canSelectTopics",false);
            }
            DialogsActivity fragment = new DialogsActivity(args);
            fragment.setDelegate((fragment1, dids, message, param, notify, scheduleDate, scheduleRepeatPeriod, topicsFragment) -> {
                if (makuConfirmedSelection != null) {
                    if (!makuSameMediaSelection(makuConfirmedSelection,makuOwner,false)
                            || dids == null || dids.isEmpty() || dids.get(0) == null
                            || fragment1.getCurrentAccount() != profileActivity.getCurrentAccount()) return false;
                    final long destination = dids.get(0).dialogId;
                    if (dids.size() != 1 || destination == makuOwner || message != null
                            || !notify || scheduleDate != 0 || scheduleRepeatPeriod != 0) {
                        return org.telegram.makugram.SelectionForward.confirm(fragment1,dids,makuOwner,
                                makuConfirmedSelection,false,message,notify,scheduleDate,scheduleRepeatPeriod,
                                () -> makuSameMediaSelection(makuConfirmedSelection,makuOwner,false),
                                () -> closeActionMode(false));
                    }
                    if (destination == 0 || dids.get(0).topicId != 0 || DialogObject.isEncryptedDialog(destination)
                            || profileActivity.getMessagesController().isMonoForum(destination)) return false;
                    if (destination < 0) {
                        TLGen_Chat target = profileActivity.getMessagesController().getChat(-destination);
                        if (target == null || ChatObject.isForum(target) || ChatObject.isNotInChat(target)) return false;
                        for (MessageObject selected : makuConfirmedSelection) {
                            int sendError = SendMessagesHelper.canSendMessageToChat(target,selected);
                            if (sendError != 0) {
                                AlertsCreator.showSendMediaAlert(sendError,fragment1,null);
                                return false;
                            }
                        }
                    }
                    Bundle draftArgs = new Bundle();
                    draftArgs.putLong(destination > 0 ? "user_id" : "chat_id",Math.abs(destination));
                    if (!profileActivity.getMessagesController().checkCanOpenChat(draftArgs,fragment1)) return false;
                    ChatActivity draft = new ChatActivity(draftArgs);
                    draft.setCurrentAccount(profileActivity.getCurrentAccount());
                    if (!fragment1.presentFragment(draft,true)) return false;
                    draft.showFieldPanelForForward(true,new ArrayList<>(makuConfirmedSelection));
                    closeActionMode(false);
                    return true;
                }
                if (selectedFiles[0].size() + selectedFiles[1].size() > 100) return false;
                ArrayList<MessageObject> fmessages = new ArrayList<>();''')


def apply(root):
    paths = root / JAVA / 'ui'
    pending = {}
    for rel,operation in [('ChatActivity.java',chat),('PhotoViewer.java',viewer),('Components/SharedMediaLayout.java',shared)]:
        path = paths / rel
        pending[path] = operation(path.read_text())
    settings = root / JAVA / 'makugram/MakuSettingsActivity.java'
    source = once(settings.read_text(), 'Выбор сохраняется в чате. Неполные альбомы', 'Выбор сохраняется в чате. При расширенном выделении можно переслать до 1000 медиа, включая целые альбомы, нескольким получателям. Неполные альбомы')
    pending[settings] = once(source, 'Selection is retained in the chat. Partial albums', 'Selection is retained in the chat. Expanded selection supports up to 1000 media items including complete albums and multiple recipients. Partial albums')
    for path,content in pending.items():
        path.write_text(content)
