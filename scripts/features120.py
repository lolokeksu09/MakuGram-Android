"""Plan v1.2 changes against the checked 091 output before writing to the checkout."""
import hashlib
import pathlib
import subprocess
import tempfile

JAVA = pathlib.Path('TMessagesProj/src/main/java/org/telegram')
PKG = 'org.telegram.ventrygram.'
PORT = PKG + 'Port120.'
EXTRA = {
         'ui/NotificationsSettingsActivity.java': 'a2b93bfa10ae5b734d1f5b29ec9c6c8e56067b31',
         'ui/Components/ChatAttachAlertLocationLayout.java': '9c25b2bbf3473106a15ee3f713530edc4d7acce0',
         'ui/MainTabsActivity.java': '002416f52aef665ace3a0b25a0486ad6bec9234c',
         'ui/FilteredSearchView.java': '0d05f43c857e8e1b1fe69656dfbf6a249c3c4f5d',
         'ui/Adapters/FiltersView.java': '9ee97d774bcad92d2bb1d7b22a71e24e9e224ae4',
         'messenger/FileLoadOperation.java': 'f4f2b85e54ae92b4ecc2e6e1630775a60b7d6b41',
         'ui/ActionBar/MessageDrawable.java': 'c4580d2c09eb5aa936c5788627796ac27877ae07',
         'ui/Components/glass/GlassTabView.java': 'a4e8036d9e2fa4abe7bdda9772f6e05994866abb',
         'ui/MainTabsLayout.java': 'a08be666111a93141abd5fe7da11ba844d402635',
         'ui/ActionBar/ActionBarPopupWindow.java': 'f48324a6b46de53cb9fc0d5a2237e04c23f2183b',
         'ui/IntroActivity.java': '4dd8e0496ab92314b68ad29182f343c1743e8346',
         'ui/Stories/DialogStoriesCell.java': 'fcacc6372de762180f19a4a902bbb4b435e849e9',
         'ui/ActionBar/Theme.java': '4f999e0147ff166ec527f2e5b6d145bbb3b21678',
         'messenger/LocationController.java': '0975af0d36a4d034603986210fe61146ea8619ac',
         'ui/LocationActivity.java': 'efe30bd6a38c26fdc378a67c0e2f7016a40f7788',
         'ui/EmojiAnimationsOverlay.java': '66b14344874f3edf16a14b056b4015bf9262bd23',
         'ui/LoginActivity.java': 'a31ccd58663090e838ceb58d611f654f97445758',
         'messenger/ApplicationLoader.java': '1857c289f44a1d83fbc07cf406603d53c657c34b',
         'messenger/PushListenerController.java': 'f8544543ab8b40e37a67f9124c89adc87d79c83c',
         'ui/TopicsFragment.java': 'eac3596de309341af20158e4ebc8555906e689f3',
         'ui/Components/ShareAlert.java': '6ce930420d1fd703f547e0d2cda34506e65db498',
         'ui/Adapters/SearchAdapterHelper.java': '84e6156ef5fbe1e0413aab8cbcfd08115cc2bb49',
         'messenger/ImageReceiver.java': '02c11d3f83659317a616f420ca8d682ee462052e',
         'tgnet/ConnectionsManager.java': '3efcf9c3658dace4dd9f06cc98683d92bdaf8bf6',
         'messenger/SendMessagesHelper.java': '35f52052a4daf9d7bc5ccda9e87e9b12e453f0e0',
         'ui/LaunchActivity.java': '27edf0861cd1d4c320b48e6e26159690d6fea3c8','ui/Stories/StoriesController.java': '26b62070230d539215db7f5b088706166b4e4986',
         'messenger/NotificationDismissReceiver.java': 'ab7c91db9be5af2e0ed33a07f1d03944488ff3d6'}


def once(s, old, new):
    if s.count(old) != 1:
        raise ValueError(f'Port 1.2 expected one anchor, got {s.count(old)}: {old[:90]}')
    return s.replace(old, new, 1)


def notification_pause(s):
    # A muted account must still process an empty queue, sign-out or account switch.
    clean = '''if (!getUserConfig().isClientActivated() || pushMessages.isEmpty() && storyPushMessages.isEmpty() || !SharedConfig.showNotificationsForAllAccounts && currentAccount != UserConfig.selectedAccount) {
            dismissNotification();
            return;
        }'''
    return once(s, clean, clean + '''
        if (org.telegram.ventrygram.Port120.muted()) {
            hideNotifications();
            return;
        }''')


def revoke_session(source, config, controller, indent):
    # Keep Telegram's early config reset on revocation, after owner-bound cleanup.
    old = config + '.clearConfig();\n' + indent + controller + '.performLogout(0);'
    return once(source, old, controller + '.performRevokedLogout();')


def logout_controller(source):
    source = once(source, 'public void performLogout(int type) {', '''public void performLogout(int type) {
        performLogout(type, false);
    }

    public void performRevokedLogout() {
        performLogout(0, true);
    }

    private void performLogout(int type, boolean revoked) {
        final long logoutOwner = getUserConfig().getClientUserId();
        org.telegram.ventrygram.RecentReads.clear(logoutOwner);
        if (revoked) getUserConfig().clearConfig();''')
    return once(source, '\n        getUserConfig().clearConfig();',
                '\n        if (!revoked) getUserConfig().clearConfig();')


def apply(root):
    def edit(path, fn):
        p = root / JAVA / (path + '.java')
        p.write_text(fn(p.read_text(encoding="utf-8")),encoding="utf-8")

    def controller(s):
        a='getNotificationCenter().addObserver(messagesController, NotificationCenter.fileUploaded);'
        s=once(s,a,a+'\n            getNotificationCenter().addObserver(messagesController, NotificationCenter.messagesDeleted);')
        a='public void didReceivedNotification(int id, int account, Object... args) {\n        if (id == NotificationCenter.fileUploaded) {'
        s=once(s,a,'''public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.messagesDeleted) {
            if (account == currentAccount && args.length >= 2 && args[0] instanceof java.util.List
                    && args[1] instanceof Number && (args.length < 3 || !Boolean.TRUE.equals(args[2]))) {
                org.telegram.ventrygram.RecentReads.forgetDeleted(currentAccount, ((Number)args[1]).longValue(), (java.util.List<?>)args[0]);
            }
            return;
        }
        if (id == NotificationCenter.fileUploaded) {''')
        s=logout_controller(s)
        s=once(s,'if (!ignoreSetOnline &&','if (!'+PORT+'ghost(currentAccount, "ghostHideOnline") && !ignoreSetOnline &&')
        s=once(s,'if (action == 0 && !DialogObject.isEncryptedDialog(dialogId)\n                && org.telegram.ventrygram.VentrySettings.hideTypingStatus',
            'if (action != 2 && ('+PORT+'ghost(currentAccount, "hideActivity") || (action == 0 && org.telegram.ventrygram.VentrySettings.hideTypingStatus')
        s=once(s,'getUserConfig().getClientUserId())) {\n            return false;\n        }\n        final long selfId',
            'getUserConfig().getClientUserId())))) {\n            return false;\n        }\n        final long selfId')
        for anchor, did in [('public void markDialogAsRead(long dialogId,','dialogId'),
                             ('public void markMentionsAsRead(long dialogId,','dialogId'),
                             ('public void markMentionMessageAsRead(int mid,','did'),
                             ('public void markMessageContentAsRead(MessageObject messageObject)', 'messageObject.getDialogId()')]:
            line=next(l for l in s.splitlines() if anchor in l)
            condition='!DialogObject.isEncryptedDialog('+did+')'
            if 'Content' in anchor:
                condition+=' && !messageObject.isEphemeral() && !messageObject.isSecretMedia()'
            s=once(s,line,line+'\n        if ('+PORT+'ghost(currentAccount, "ghostMarkRead") && '+condition+') return;')
        # Telegram may queue a read for later. Recheck the account preference at dispatch.
        for anchor, did in [('private void completeReadTask(ReadTask task) {','task.dialogId'),
                            ('public void markAllTopicsAsRead(long did) {','did'),
                            ('public void markReactionsAsRead(long dialogId, long topicId) {','dialogId'),
                            ('public void markPollVotesAsRead(long dialogId, long topicId) {','dialogId')]:
            s=once(s,anchor,anchor+'\n        if ('+PORT+'ghost(currentAccount, "ghostMarkRead") && !DialogObject.isEncryptedDialog('+did+')) return;')
        return s

    def stories(s):
        for decl in ['public boolean markStoryAsRead(TLGen_PeerStories userStories, TL_stories.StoryItem storyItem, boolean profile) {','protected boolean markAsRead(int storyId) {\n            if (seenStories.contains(storyId)) return false;']:
            s=once(s,decl,decl+'\n            if ('+PORT+'ghost(currentAccount, "ghostHideStoriesView")) return false;')
        return s

    def chat(s):
        anchor='searchIconItem = menu.addItem(search,'
        s=once(s,anchor,'''if (chatMode == MODE_DEFAULT && currentChat != null && ChatObject.isChannel(currentChat)
                    && ChatObject.hasAdminRights(currentChat) && org.telegram.ventrygram.Port120.flag(currentAccount,"showAdminLogButtonInTopBar",false)) {
                menu.addItem(19121, R.drawable.msg_log).setContentDescription(getString(R.string.EventLog));
            }
            '''+anchor)
        anchor='} else if (id == search) {'
        s=once(s,anchor,''' } else if (id == 19121) {
                    if (currentChat != null && ChatObject.hasAdminRights(currentChat)) presentFragment(new ChannelAdminLogActivity(currentChat));
                '''+anchor)
        anchor='if (chatMode != MODE_SCHEDULED && messageObject != null) {'
        s=once(s,anchor,anchor+'''
                if (visibleToBeRead && view.getBottom()>0 && view.getTop()<height && chatMode == MODE_DEFAULT && currentChat != null && currentChat.broadcast
                        && !inPreviewMode && !isPaused() && !isPeerNoForwards()
                        && org.telegram.ventrygram.Port120.flag(currentAccount,"recentReadPostsEnabled",false)) {
                    org.telegram.ventrygram.RecentReads.record(currentAccount, messageObject);
                }''')
        s=once(s,'boolean visible = reactionsMentionCount > 0 &&','boolean visible = !'+PORT+'flag(currentAccount,"disableReactionNotifications",false) && reactionsMentionCount > 0 &&')
        header='updateScrimSourceBitmap();\n                    headerItem.setSubItemShown(MAKU_PERIOD_DELETE, makuPeriodDeleteAllowed());'
        header_extra=''
        for option, name in [('search','Search'),('clear_history','Clear'),('report','Report'),('delete_chat','Delete')]:
            header_extra+='\n                    if ('+PORT+'flag(currentAccount,"hideMenu'+name+'",false)) headerItem.hideSubItem('+option+');'
        s=once(s,header,header+header_extra)
        anchor='menu.add(R.id.menu_groupbolditalic, R.id.menu_regular, order++, LocaleController.getString(R.string.Regular));'
        extra=''
        for item in ('quote','spoiler','bold','italic','mono','strike','underline','link'):
            extra+='\n        if ('+PORT+'flag(UserConfig.selectedAccount,"format_'+item+'",false) && menu.findItem(R.id.menu_'+item+')!=null) menu.findItem(R.id.menu_'+item+').setVisible(false);'
        s=once(s,anchor,anchor+extra)
        anchor='case OPTION_REPLY: {'
        s=once(s,anchor,'''case 19122: {
                final long peer = org.telegram.ventrygram.Port120.privateAuthor(currentAccount, selectedObject);
                if (peer > 0 && currentChat != null && !isPeerNoForwards() && !isPaused()
                        && currentAccount == UserConfig.selectedAccount) {
                    final MessageObject original = selectedObject;
                    Bundle args = new Bundle();
                    args.putLong("user_id",peer);
                    if (getMessagesController().checkCanOpenChat(args,this)) {
                        ChatActivity dest = new ChatActivity(args);
                        if (presentFragment(dest)) dest.showFieldPanelForReplyQuote(original,null);
                    }
                }
                break;
            }
            '''+anchor)
        anchor='if (showWelcomeMessageRevertOption(primaryMessage)) {'
        s=once(s,anchor,'''if (items.size()==options.size() && icons.size()==options.size() && chatMode==MODE_DEFAULT) {
            int after = options.indexOf(OPTION_REPLY)+1;
            if (after>0 && currentChat!=null && (!ChatObject.isChannel(currentChat)||currentChat.megagroup)
                    && !isPeerNoForwards() && org.telegram.ventrygram.Port120.privateAuthor(currentAccount,message)>0) {
                items.add(after, "ru".equals(LocaleController.getInstance().getCurrentLocale().getLanguage())?"Ответить лично":"Reply privately");
                icons.add(after,R.drawable.msg_discussion);
                options.add(after,19122);
            }
        }
        '''+anchor)
        # Keep native restrictions for protected and ephemeral content in both selection paths.
        start=s.index('    private boolean makuForwardItem(')
        end=s.index('    private ArrayList<MessageObject> makuForwardGroupSnapshot',start)
        more=''' || message.type == MessageObject.TYPE_FILE
                    || message.type == MessageObject.TYPE_MUSIC || message.type == MessageObject.TYPE_VOICE
                    || message.type == MessageObject.TYPE_GIF || message.type == MessageObject.TYPE_ROUND_VIDEO'''
        s=s[:start]+once(s[start:end],'message.type == MessageObject.TYPE_VIDEO);','message.type == MessageObject.TYPE_VIDEO'+more+');')+s[end:]
        start=s.index('    private boolean makuEligibleExpandedMessage(')
        end=s.index('    private boolean makuExpandedSelectionValid',start)
        s=s[:start]+once(s[start:end],'message.type == MessageObject.TYPE_VIDEO);','message.type == MessageObject.TYPE_VIDEO'+more+');')+s[end:]
        start=s.index('    private ArrayList<MessageObject> makuSelectedForwardSnapshot(')
        end=s.index('    private void makuOpenSelectedForward', start)
        s=s[:start]+once(s[start:end],'if (count < 2 || count > 100) return null;\n        ArrayList<MessageObject> result =','if (count < 2 || count > (makuExpandedSelectionContext() ? MAKU_EXPANDED_SELECTION_LIMIT : MAKU_NATIVE_SELECTION_LIMIT)) return null;\n        ArrayList<MessageObject> result =')+s[end:]
        s=once(s,'if (makuWithoutAuthor || fragment.isQuote || forwardingMessage != null || !makuExpandedSelectionValid()', 'if (fragment.isQuote || forwardingMessage != null || !makuExpandedSelectionValid()')
        s=once(s,'// One explicitly confirmed native operation; no custom queue, history wipe or retries.\n                    getMessagesController().deleteMessages(new ArrayList<>(ids), null, null, dialog, 0, true, MODE_DEFAULT);',
        '''// Telegram accepts at most 100 message ids in a batch.
                    for (int offset=0; offset<ids.size(); offset+=100) {
                        ArrayList<Integer> batch=new ArrayList<>(ids.subList(offset,Math.min(ids.size(),offset+100)));
                        getMessagesController().deleteMessages(batch,null,null,dialog,0,true,MODE_DEFAULT);
                    }''')
        return s.replace("Более 100 подходящих","Более 1000 подходящих").replace("More than 100 eligible loaded","More than 1000 eligible loaded")

    def notifications(s):
        s=notification_pause(s)
        s=once(s,'if (!hasCallback && Build.VERSION.SDK_INT < 24', 'if (!'+PORT+'flag(currentAccount,"hideReplyButton",false) && !hasCallback && Build.VERSION.SDK_INT < 24')
        s=once(s,'if ((!isChannel || isSupergroup) && canReply &&', 'if (!'+PORT+'flag(currentAccount,"hideReplyButton",false) && (!isChannel || isSupergroup) && canReply &&')
        # Copy only the preview whose message passed the permissions checks.
        a='boolean[] preview = new boolean[1];'
        s=once(s,a,a+'\n            String makuCopyPreview = null;')
        a='String message = getShortStringForMessage(messageObject, senderName, preview);'
        s=once(s,a,a+'\n                    if (messageObject == lastMessageObject && preview[0]) makuCopyPreview = message;')
        a='if (dialogKey.dialogId != UserObject.VERIFY && dialogKey.dialogId != UserObject.OAUTH) {'
        s=once(s,a,a+'''
                int makuActions = dialogKey.story || waitingForPasscode || copybutton!=null ? 0 :
                        org.telegram.ventrygram.Port120.actions(builder,currentAccount,internalId,lastMessageObject,makuCopyPreview!=null,makuCopyPreview);''')
        return once(s,'if (!waitingForPasscode && !dialogKey.story && (lastMessageObject == null', 'if (makuActions+(wearReplyAction!=null?1:0)<3 && !waitingForPasscode && !dialogKey.story && (lastMessageObject == null')

    edit("messenger/MessagesController",controller)
    edit("tgnet/ConnectionsManager", lambda s: revoke_session(s, 'accountInstance.getUserConfig()',
         'accountInstance.getMessagesController()', ' ' * 16))
    edit("messenger/PushListenerController", lambda s: revoke_session(s, 'UserConfig.getInstance(accountFinal)',
         'MessagesController.getInstance(accountFinal)', ' ' * 36))
    edit("messenger/ApplicationLoader", lambda s: once(s, '                FeedReports.resume(a);',
         '                FeedReports.resume(a);\n                org.telegram.ventrygram.RecentReads.enforceRetention(user.id);'))
    edit("ui/Stories/StoriesController",stories)
    edit("ui/ChatActivity",chat)
    edit("messenger/NotificationsController",notifications)
    edit("messenger/NotificationDismissReceiver",lambda s:once(s,'long dialogId = intent.getLongExtra','if ('+PORT+'handle(context,intent,currentAccount)) return;\n        long dialogId = intent.getLongExtra'))
    def streamer_cell(s):
        s=once(s,'if (makuMaskedDialogUser()) {\n            nameString =',
            'if (makuMaskedDialogUser() || org.telegram.ventrygram.VentrySettings.streamerForAccount(getContext(),currentAccount)) {\n            nameString =')
        s=once(s,'if (isDialogCell && currentDialogFolderId == 0 && currentDialogCommunityId == 0 && !isTopic\n                && org.telegram.ventrygram.VentrySettings.shouldConcealMessage(getContext(), currentAccount, message)) {',
            'if (org.telegram.ventrygram.VentrySettings.streamerForAccount(getContext(),currentAccount) || (isDialogCell && currentDialogFolderId == 0 && currentDialogCommunityId == 0 && !isTopic\n                && org.telegram.ventrygram.VentrySettings.shouldConcealMessage(getContext(), currentAccount, message))) {')
        return s.replace('if (makuMaskedDialogUser()) {','if (makuMaskedDialogUser() || org.telegram.ventrygram.VentrySettings.streamerForAccount(getContext(),currentAccount)) {')
    edit("ui/Cells/DialogCell",streamer_cell)
    edit("ui/Components/ChatAvatarContainer",lambda s:once(s,'value = Emoji.replaceEmoji(value, titleTextView.getPaint().getFontMetricsInt(), false);',
        'if (org.telegram.ventrygram.VentrySettings.streamerForAccount(getContext(),currentAccount)) value = org.telegram.ventrygram.VentrySettings.hiddenUserLabel();\n            value = Emoji.replaceEmoji(value, titleTextView.getPaint().getFontMetricsInt(), false);'))
    edit("ui/Cells/DialogCell",lambda s:once(s,'drawReactionMention = reactionMentionCount > 0;', 'drawReactionMention = reactionMentionCount > 0 && !'+PORT+'flag(currentAccount,"disableReactionNotifications",false);'))
    edit("ui/ProfileActivity",lambda s:once(s,'ru ? "ID · нажмите для копирования" : "ID · tap to copy", true);','(ru ? "ID · нажмите для копирования" : "ID · tap to copy") + '+PORT+'registration(currentAccount,userId), true);'))
    edit("ui/Cells/ChatMessageCell",lambda s:once(s,'viewsTextWidth = (int) Math.ceil(Theme.chat_timePaint.measureText(currentViewsString));',
        '''if (messageObject.messageOwner.post && messageObject.messageOwner.forwards > 0
                    && org.telegram.ventrygram.Port120.flag(messageObject.currentAccount,"showChannelForwards",true)) {
                currentViewsString += "  ↗ " + LocaleController.formatShortNumber(messageObject.messageOwner.forwards,null);
            }
            viewsTextWidth = (int) Math.ceil(Theme.chat_timePaint.measureText(currentViewsString));'''))
    edit("ui/DialogsActivity",lambda s:once(s,'public void onResume() {\n        super.onResume();','public void onResume() {\n        super.onResume();\n        if (!onlySelect && folderId==0) org.telegram.ventrygram.PortUpdater.check(this,false);'))


def plan(checkout,updates,additions,extensions):
    """Apply all extra edits in staging so a bad anchor cannot leave a mixed checkout."""
    with tempfile.TemporaryDirectory() as tmp:
        stage=pathlib.Path(tmp)
        updates=list(updates)
        for rel,expected in EXTRA.items():
            dest=checkout/JAVA/rel
            raw=dest.read_bytes() if dest.exists() else subprocess.check_output(['git','-C',str(checkout),'show','HEAD:'+(JAVA/rel).as_posix()])
            if hashlib.sha1(f'blob {len(raw)}\0'.encode()+raw).hexdigest()!=expected:
                raise ValueError('Port 1.2 upstream mismatch: '+rel)
            (updates if dest.exists() else additions).append((dest,raw))
        for dest,data in updates+additions:
            f=stage/dest.relative_to(checkout)
            f.parent.mkdir(parents=True,exist_ok=True)
            f.write_bytes(data)
        apply(stage)
        for module in extensions:
            module.apply(stage)
        return tuple([(p,(stage/p.relative_to(checkout)).read_bytes()) for p,_ in group] for group in (updates,additions))
