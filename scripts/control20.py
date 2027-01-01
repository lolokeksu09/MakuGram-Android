# SPDX-License-Identifier: GPL-3.0-only
"""Install Ventry Control hooks on the checked Telegram 13.5 overlay, after ventry_native."""
from features120 import JAVA, once

PREFIX = 'org.telegram.ventrygram.'
FOCUS = PREFIX + 'VentryFocus.'
INSIGHTS = PREFIX + 'VentryInsights.'


def effect(source, key, mode, expected):
    flag = PREFIX + f'Port120.flag(currentAccount,"v3Clean{key}",false)'
    if source.count(flag) != expected:
        raise ValueError(f'Unexpected Ventry visibility flags for {key}')
    return source.replace(flag, f'({flag} || {FOCUS}hide(currentAccount, {FOCUS}{mode}))')


def dialogs(source):
    source = effect(source, 'Stories', 'STORIES', 2)
    source = effect(source, 'Compose', 'COMPOSE', 1)
    anchor = '    private boolean ventryMainChats() {'
    source = once(source, anchor, '''    private final org.telegram.ventrygram.VentryFocus.Watch ventryFocusWatch = new org.telegram.ventrygram.VentryFocus.Watch();
    private final org.telegram.ventrygram.VentryControl.HeaderPress ventryHeaderPress = new org.telegram.ventrygram.VentryControl.HeaderPress();

    private void ventryRefreshFocus() {
        updateStoriesVisibility(false);
        updateFloatingButtonVisibility(false);
        if (searchViewPager != null && searchViewPager.dialogsSearchAdapter != null)
            searchViewPager.dialogsSearchAdapter.notifyDataSetChanged();
    }

''' + anchor)
    anchor = '            return clickHelper.onTouchEvent(this, ev) || super.dispatchTouchEvent(ev);'
    source = once(source, anchor, '''            View title = dialogStoriesCell == null ? null : dialogStoriesCell.ventryHeaderLogo();
            if (title == null && actionBar != null) {
                title = actionBar.getTitleTextView();
                if (title == null) title = actionBar.getTitlesContainer();
            }
            if (ventryHeaderPress.onTouch(DialogsActivity.this, title, ev,
                    ventryMainChats() && !searching && !searchIsShowed && actionBar != null && !actionBar.isActionModeShowed())) {
                MotionEvent cancel = MotionEvent.obtain(ev);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                try {
                    clickHelper.onTouchEvent(this, cancel);
                    super.dispatchTouchEvent(cancel);
                } finally {
                    cancel.recycle();
                }
                return true;
            }
''' + anchor)
    anchor = '''        if (ventryMainChats()) {
            if (floatingButton3 != null) floatingButton3.updateColors();'''
    source = once(source, anchor, '''        if (ventryMainChats()) {
            ventryRefreshFocus();
            ventryFocusWatch.start(currentAccount, this::ventryRefreshFocus);
            if (floatingButton3 != null) floatingButton3.updateColors();''')
    for method in ('onPause', 'onFragmentDestroy'):
        anchor = '    public void ' + method + '() {'
        source = once(source, anchor, anchor + '\n        ventryFocusWatch.stop();')
    return source


def stories(source):
    anchor = '    public void refreshVentryLogo() {'
    return once(source, anchor, """    public android.view.View ventryHeaderLogo() {
        return telegramLogoView != null && telegramLogoView.isShown() && telegramLogoView.getAlpha() > .5f
                ? telegramLogoView : null;
    }

""" + anchor)


def search(source):
    return effect(source, 'Search', 'HINTS', 1)


def messages(source):
    # A private chat exception covers ordinary read receipts. All content, live location,
    # poll, reaction, mention and story protections keep their original behavior.
    for anchor, peer in (
            ('    private void completeReadTask(ReadTask task) {', 'task.dialogId'),
            ('    public void markDialogAsRead(long dialogId, int maxPositiveId, int maxNegativeId, int maxDate, boolean popup, long threadId, int countDiff, boolean readNow, int scheduledCount) {', 'dialogId')):
        guard = f'{PREFIX}Port120.ghost(currentAccount, "ghostMarkRead")'
        line = f'{anchor}\n        if ({guard} && !DialogObject.isEncryptedDialog({peer})) return;'
        source = once(source, line, line.replace(guard, f'{PREFIX}VentryGhost.blockRead(currentAccount, {peer})'))
    return source


def launch(source):
    anchor = '    protected void onResume() {\n        super.onResume();'
    source = once(source, anchor, anchor + f'\n        {INSIGHTS}resume(UserConfig.selectedAccount);')
    anchor = '    protected void onPause() {\n        super.onPause();'
    source = once(source, anchor, anchor + f'\n        {INSIGHTS}pause();\n        org.telegram.ventrygram.VentryTools.leaveWindow();')
    anchor = '        UserConfig.selectedAccount = account;\n        UserConfig.getInstance(0).saveConfig(false);'
    return once(source, anchor, anchor + f'\n        if (isResumed) {INSIGHTS}resume(account);')


def chat(source):
    anchor = '''                if (!isPaused() && !org.telegram.ventrygram.VentryDialogs.canStay(this, currentAccount, dialog_id))
                    finishFragment(false);
            });
            return;
        }
        if (getContext() != null) {'''
    return once(source, anchor, anchor.replace('        if (getContext() != null) {',
            f'        {INSIGHTS}chatVisible(currentAccount);\n        if (getContext() != null) {{'))


PATCHES = {'ui/DialogsActivity.java': dialogs, 'ui/Adapters/DialogsSearchAdapter.java': search,
           'messenger/MessagesController.java': messages, 'ui/LaunchActivity.java': launch,
           'ui/ChatActivity.java': chat, 'ui/Stories/DialogStoriesCell.java': stories}


def apply(root):
    changes = {}
    for name, patch in PATCHES.items():
        path = root / JAVA / name
        original = path.read_text(encoding='utf-8')
        if any(PREFIX + cls + '.' in original for cls in ('VentryInsights', 'VentryFocus', 'VentryGhost')):
            raise ValueError('Ventry Control hooks already installed in ' + name)
        changes[path] = patch(original)
    for path, source in changes.items():
        path.write_text(source, encoding='utf-8')
