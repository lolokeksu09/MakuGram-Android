# SPDX-License-Identifier: GPL-3.0-only
"""Apply ordinary search visibility before building Telegram's date and media rows."""
from features120 import JAVA, once

POLICY = '''
    // Pagination belongs to the server's page. A hidden last item must still advance the cursor.
    private static final class VentryCursor {
        private static final int EMPTY_LIMIT = 4;
        int id, read, hiddenPages;
        long peer;
        final HashSet<MessageHashId> deniedEdits = new HashSet<>();
        final HashSet<MessageHashId> deleted = new HashSet<>();
        boolean more;

        boolean accept(ArrayList<MessageObject> page, int count,
                       java.util.function.Predicate<MessageObject> allowed) {
            int size = page.size();
            MessageObject last = size > 0 ? page.get(size - 1) : null;
            if (last == null || last.getId() <= 0 || last.getDialogId() == 0
                    || (last.getId() == id && last.getDialogId() == peer)) {
                page.clear();
                return more = false;
            }
            id = last.getId();
            peer = last.getDialogId();
            read += size;
            page.removeIf(item -> !allowed.test(item));
            hiddenPages = page.isEmpty() ? hiddenPages + 1 : 0;
            return more = read < count;
        }

        boolean needsNext(int visible) { return more && visible == 0 && hiddenPages < EMPTY_LIMIT; }
        boolean paused() { return more && hiddenPages >= EMPTY_LIMIT; }
    }

    private VentryCursor ventryPage = new VentryCursor();

    private boolean ventryCurrent(int generation) {
        return requestIndex == generation && ventryOwner > 0 && ventryAccount == UserConfig.selectedAccount
                && parentFragment.getCurrentAccount() == ventryAccount
                && UserConfig.getInstance(ventryAccount).getClientUserId() == ventryOwner;
    }

    private boolean ventryVisible(MessageObject item) {
        if (!ventryCurrent(requestIndex) || item == null || item.currentAccount != ventryAccount
                || item.messageOwner == null || item.deleted || item.getId() <= 0) return false;
        try {
            long did = item.getDialogId();
            return did != 0 && !org.telegram.ventrygram.VentryDialogs.isSecret(ventryAccount, did)
                    && !org.telegram.ventrygram.VentrySettings.rejectSearch(getContext(), ventryAccount, item);
        } catch (RuntimeException invalidState) {
            return false;
        }
    }

    private boolean ventryKeep(MessageObject item) {
        if (!ventryVisible(item)) return false;
        long did = item.getDialogId();
        if (!ventryPage.deniedEdits.isEmpty() && ventryPage.deniedEdits.contains(new MessageHashId(item.getId(), did)))
            return false;
        if (ventryPage.deleted.isEmpty()) return true;
        long scope = did < 0 && ChatObject.isChannel(-did, ventryAccount) ? -did : 0;
        return !ventryPage.deleted.contains(new MessageHashId(item.getId(), scope));
    }

    private boolean ventryTip(Object tip) {
        if (!ventryCurrent(requestIndex)) return false;
        try {
            long did = tip instanceof TLGen_User user ? user.id : tip instanceof TLGen_Chat chat ? -chat.id : 0;
            return did != 0 && !org.telegram.ventrygram.VentryDialogs.isSecret(ventryAccount, did)
                    && !org.telegram.ventrygram.VentrySettings.hiddenDialogs(getContext(), ventryOwner).contains(did)
                    && (!(tip instanceof TLGen_User user) ||
                        !org.telegram.ventrygram.VentrySettings.isFullyHiddenUser(getContext(), ventryAccount, user));
        } catch (RuntimeException invalidState) {
            return false;
        }
    }
'''

LIFETIME = '''
    private final int ventryAccount;
    private final long ventryOwner;
    private int ventryToken;
    private boolean ventryResume;
    private android.widget.Button ventryNext;
    private final org.telegram.ventrygram.HiddenStore.Watch ventryWatch = new org.telegram.ventrygram.HiddenStore.Watch();

    private void ventryStop() {
        requestIndex++;
        if (searchRunnable != null) AndroidUtilities.cancelRunOnUIThread(searchRunnable);
        searchRunnable = null;
        if (ventryToken != 0) ConnectionsManager.getInstance(ventryAccount).cancelRequest(ventryToken, true);
        ventryToken = 0;
        isLoading = false;
    }

    private void ventryPrompt(int title) {
        if (ventryNext != null) {
            removeView(ventryNext);
            ventryNext = null;
        }
        if (title == 0) return;
        ventryNext = new android.widget.Button(getContext());
        ventryNext.setText(LocaleController.getString(title));
        ventryNext.setOnClickListener(v -> {
            if (v != ventryNext || !ventryCurrent(requestIndex)) return;
            ventryPage.hiddenPages = 0;
            endReached = false;
            ventryMore(requestIndex);
        });
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2,
                android.view.Gravity.BOTTOM | android.view.Gravity.CENTER_HORIZONTAL);
        lp.bottomMargin = getPaddingBottom() + AndroidUtilities.dp(12);
        addView(ventryNext, lp);
    }

    // Rebuild every index together. Nothing from a rejected row remains in the media adapter.
    private void ventryRecheck() {
        ventryRecheck(false);
    }

    private void ventryRecheck(boolean refreshRows) {
        int before = messages.size();
        if (messages.removeIf(item -> !ventryKeep(item))) {
            totalCount = Math.max(messages.size(), totalCount - (before - messages.size()));
            sections.clear();
            sectionArrays.clear();
            messagesById.clear();
            for (MessageObject item : messages) {
                if (!sectionArrays.containsKey(item.monthKey)) {
                    sections.add(item.monthKey);
                    sectionArrays.put(item.monthKey, new ArrayList<>());
                }
                sectionArrays.get(item.monthKey).add(item);
                messagesById.put(item.getId(), item);
            }
            refreshRows = true;
        }
        if (refreshRows && adapter != null) adapter.notifyDataSetChanged();
        if (localTipChats.removeIf(tip -> !ventryTip(tip)) && delegate != null) {
            delegate.updateFiltersView(TextUtils.isEmpty(currentDataQuery), localTipChats, localTipDates, localTipArchive);
        }
    }

    private void ventryMore(int generation) {
        if (!ventryCurrent(generation) || isLoading || endReached || !isAttachedToWindow()) return;
        search(currentSearchDialogId, currentSearchCommunityId, currentSearchMinDate, currentSearchMaxDate,
                currentSearchFilter, currentIncludeFolder, lastMessagesSearchString, false);
    }
'''


def patch(s):
    anchor = '    private int requestIndex;'
    s = once(s, anchor, anchor + POLICY + LIFETIME)
    anchor = '        parentFragment = fragment;'
    s = once(s, anchor, anchor + '''
        ventryAccount = fragment.getCurrentAccount();
        ventryOwner = UserConfig.getInstance(ventryAccount).getClientUserId();''')

    # A queued scroll or a hidden page must never resurrect the previous query.
    more = 'search(currentSearchDialogId, currentSearchCommunityId, currentSearchMinDate, currentSearchMaxDate, currentSearchFilter, currentIncludeFolder, lastMessagesSearchString, false);'
    s = once(s, '''                    AndroidUtilities.runOnUIThread(() -> {
                        ''' + more + '''
                    });''', '''                    int generation = requestIndex;
                    AndroidUtilities.runOnUIThread(() -> ventryMore(generation));''')
    s = once(s, more, 'ventryMore(requestIndex);')
    s = once(s, '"%d%d%d%d%d%s%s"', '"%d:%d:%d:%d:%d:%s:%s"')
    s = once(s, '''        if (searchRunnable != null) {
            AndroidUtilities.cancelRunOnUIThread(searchRunnable);
        }
        AndroidUtilities.cancelRunOnUIThread(clearCurrentResultsRunnable);
        if (filterAndQueryIsSame && clearOldResults) {
            return;
        }''', '''        if (!ventryCurrent(requestIndex)) { ventryStop(); ventryRecheck(); return; }
        if (filterAndQueryIsSame && clearOldResults) return;
        ventryStop();
        ventryResume = false;
        ventryPrompt(0);
        AndroidUtilities.cancelRunOnUIThread(clearCurrentResultsRunnable);
        if (!filterAndQueryIsSame) {
            lastSearchFilterQueryString = currentSearchFilterQueryString;
            ventryPage = new VentryCursor();
            endReached = false;
            messagesById.clear();
        }''')
    anchor = '        AndroidUtilities.runOnUIThread(searchRunnable = () -> {'
    s = once(s, anchor, anchor + '''
            if (!ventryCurrent(requestId)) return;
            searchRunnable = null;
            final boolean ventryFirstPage = ventryPage.read == 0;''')
    # A retry or a reattached view can reuse the query key before receiving its first result.
    s = once(s, '                if (!TextUtils.isEmpty(finalQuery)) {',
             '                if (ventryFirstPage && !TextUtils.isEmpty(finalQuery)) {')
    s = once(s, '            FiltersView.fillTipDates(lastMessagesSearchString, dateData);',
             '            if (ventryFirstPage) FiltersView.fillTipDates(lastMessagesSearchString, dateData);')
    for action in ('messages.clear();', 'localTipChats.clear();'):
        s = once(s, '                    if (!filterAndQueryIsSame) {\n                        ' + action,
                 '                    if (ventryFirstPage) {\n                        ' + action)
    # Both messages.search and messages.searchGlobal must advance even if the whole page is hidden.
    offset = '''                if (filterAndQueryIsSame && finalQuery.equals(lastMessagesSearchString) && !messages.isEmpty()) {
                    MessageObject lastMessage = messages.get(messages.size() - 1);
                    req.offset_id = lastMessage.getId();'''
    replacement = '''                if (filterAndQueryIsSame && finalQuery.equals(lastMessagesSearchString) && ventryPage.id > 0) {
                    req.offset_id = ventryPage.id;'''
    s = once(s, offset + '\n                } else {', replacement + '\n                } else {')
    s = once(s, offset + '''
                    req.offset_rate = nextSearchRate;
                    long id = MessageObject.getPeerId(lastMessage.messageOwner.peer_id);''', replacement + '''
                    req.offset_rate = nextSearchRate;
                    long id = ventryPage.peer;''')
    anchor = 'ConnectionsManager.getInstance(currentAccount).sendRequestTyped(request, (response, error) -> {'
    s = once(s, anchor, 'ventryToken = ' + anchor)
    s = once(s, '                if (error == null) {', '                if (error == null && response != null) {')
    s = once(s, '''                    if (requestId != requestIndex) {
                        return;
                    }
                    isLoading = false;
                    if (error != null) {''', '''                    if (!ventryCurrent(requestId)) return;
                    ventryToken = 0;
                    isLoading = false;
                    if (error != null || response == null) {
                        endReached = true;
                        ventryPrompt(R.string.Retry);
                        ventryRecheck(true);''')
    s = once(s, "                        emptyView.title.setText(LocaleController.getString(R.string.SearchEmptyViewTitle2));\n                        emptyView.subtitle.setVisibility(View.VISIBLE);\n                        emptyView.subtitle.setText(LocaleController.getString(R.string.SearchEmptyViewFilteredSubtitle2));",
             "                        emptyView.title.setText(LocaleController.getString(R.string.ErrorOccurred));\n                        emptyView.subtitle.setVisibility(View.GONE);")
    s = once(s, '                    totalCount = res.count;', '''                    endReached = !ventryPage.accept(messageObjects, res.count, this::ventryKeep);
                    totalCount = messages.size() + messageObjects.size() + Math.max(0, res.count - ventryPage.read);''')
    s = once(s, '''                    if (messages.size() > totalCount) {
                        totalCount = messages.size();
                    }
                    endReached = messages.size() >= totalCount;''', '''                    if (ventryPage.paused()) {
                        endReached = true;
                        ventryPrompt(R.string.ShowMore);
                    }
                    if (endReached) totalCount = messages.size();
                    if (ventryPage.needsNext(n)) {
                        AndroidUtilities.runOnUIThread(() -> ventryMore(requestId));
                    }''')
    s = once(s, '                            localTipChats.addAll(finalResultArray);',
             '                            for (Object tip : finalResultArray) if (ventryTip(tip)) localTipChats.add(tip);')
    return lifecycle(s)


def lifecycle(s):
    # The pager may recycle a tab or temporarily detach its entire parent.
    attach = '        NotificationCenter.getInstance(lastAccount = UserConfig.selectedAccount).addWeakObserver(this, NotificationCenter.emojiLoaded);'
    s = once(s, attach, '''        lastAccount = ventryAccount;
        NotificationCenter.getInstance(lastAccount).addWeakObserver(this, NotificationCenter.emojiLoaded);
        NotificationCenter.getInstance(lastAccount).addWeakObserver(this, NotificationCenter.blockedUsersDidLoad);
        NotificationCenter.getInstance(lastAccount).addWeakObserver(this, NotificationCenter.replaceMessagesObjects);
        NotificationCenter.getInstance(lastAccount).addWeakObserver(this, NotificationCenter.appDidLogout);
        NotificationCenter.getGlobalInstance().addWeakObserver(this, NotificationCenter.activeAccountChanged);
        ventryWatch.start(getContext(), ventryOwner, this::ventryRecheck);
        ventryRecheck();
        if (ventryResume && !isLoading && ventryCurrent(requestIndex)) {
            ventryResume = false;
            search(currentSearchDialogId, currentSearchCommunityId, currentSearchMinDate, currentSearchMaxDate,
                    currentSearchFilter, currentIncludeFolder, currentSearchString, false);
        }''')
    detach = '        NotificationCenter.getInstance(lastAccount).removeObserver(this, NotificationCenter.emojiLoaded);'
    s = once(s, detach, detach + '''
        NotificationCenter.getInstance(lastAccount).removeObserver(this, NotificationCenter.blockedUsersDidLoad);
        NotificationCenter.getInstance(lastAccount).removeObserver(this, NotificationCenter.replaceMessagesObjects);
        NotificationCenter.getInstance(lastAccount).removeObserver(this, NotificationCenter.appDidLogout);
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.activeAccountChanged);
        ventryWatch.stop();
        ventryResume = isLoading || (!endReached && ventryPage.hiddenPages > 0);
        ventryStop();''')
    event = '        if (id == NotificationCenter.emojiLoaded) {'
    s = once(s, event, '''        if (id == NotificationCenter.appDidLogout ||
                (id == NotificationCenter.activeAccountChanged && !ventryCurrent(requestIndex))) {
            ventryStop();
            ventryResume = false;
            ventryPrompt(0);
            ventryPage = new VentryCursor();
            lastSearchFilterQueryString = null;
            messages.clear();
            sections.clear();
            sectionArrays.clear();
            messagesById.clear();
            localTipChats.clear();
            totalCount = 0;
            endReached = true;
            if (adapter != null) adapter.notifyDataSetChanged();
        } else if (id == NotificationCenter.blockedUsersDidLoad) {
            ventryRecheck();
        } else if (id == NotificationCenter.replaceMessagesObjects && account == ventryAccount
                && args.length >= 2 && args[0] instanceof Long did && args[1] instanceof java.util.List<?> edits) {
            boolean changed = false;
            for (Object value : edits) {
                if (value instanceof MessageObject item && item.currentAccount == account
                        && item.messageOwner != null && item.getDialogId() == did && !ventryVisible(item)) {
                    changed |= ventryPage.deniedEdits.add(new MessageHashId(item.getId(), did));
                }
            }
            if (changed) ventryRecheck();
        } else if (id == NotificationCenter.emojiLoaded) {''')
    # Preserve the non-channel namespace and the full 64-bit channel ID, including across a pending page.
    start = '    public void messagesDeleted(long channelId, ArrayList<Integer> markAsDeletedMessages) {'
    end = '    private class SharedPhotoVideoAdapter extends RecyclerListView.SelectionAdapter {'
    body = s[s.index(start):s.index(end)]
    s = once(s, body, start + '''
        if (markAsDeletedMessages == null || channelId < 0 || currentSearchString == null) return;
        boolean changed = false;
        for (Integer id : markAsDeletedMessages) {
            if (id != null && id > 0) changed |= ventryPage.deleted.add(new MessageHashId(id, channelId));
        }
        if (changed) ventryRecheck();
    }

''')
    click = '    private void onItemClick(int index, View view, MessageObject message, int a) {'
    s = once(s, click + '\n        if (message == null) {',
             click + '\n        if (!ventryKeep(message) || !messages.contains(message)) {')
    hold = '    private boolean onItemLongClick(MessageObject item, View view, int a) {'
    return once(s, hold, hold + '\n        if (!ventryKeep(item) || !messages.contains(item)) return true;')


def apply(root):
    path = root / JAVA / 'ui/FilteredSearchView.java'
    path.write_text(patch(path.read_text(encoding='utf-8')), encoding='utf-8')
