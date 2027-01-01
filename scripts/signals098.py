# SPDX-License-Identifier: GPL-3.0-only
"""Protect live map acknowledgements and interactive emoji taps outside MessagesController."""
from features120 import JAVA, once


def location(source):
    # Match the upstream spelling. Keep the read throttle untouched when suppressing a request.
    anchor = '''    public void markLiveLoactionsAsRead(long dialogId) {
        if (DialogObject.isEncryptedDialog(dialogId)) {'''
    return once(source, anchor, '''    public void markLiveLoactionsAsRead(long dialogId) {
        if (DialogObject.isEncryptedDialog(dialogId)
                || org.telegram.ventrygram.Port120.ghost(currentAccount, "ghostMarkRead")) {''')


def map_screen(source):
    # A map opened in private mode must not acknowledge on a late response or resume.
    anchor = '        final long dialog_id = messageObject.getDialogId();'
    source = once(source, anchor, anchor + '''
        final int makuSlot = currentAccount;
        final long makuOwner = getUserConfig().getClientUserId();
        final int makuGeneration = org.telegram.ventrygram.Port120.readGeneration(makuSlot);
        final boolean makuWasVisible = !org.telegram.ventrygram.Port120.ghost(makuSlot, "ghostMarkRead");
        final java.util.function.BooleanSupplier makuCanRead = () -> makuWasVisible && !isFinished
                && currentAccount == makuSlot && dialogId == dialog_id
                && org.telegram.messenger.UserConfig.selectedAccount == makuSlot
                && makuOwner > 0 && makuOwner == getUserConfig().getClientUserId()
                && makuGeneration == org.telegram.ventrygram.Port120.readGeneration(makuSlot)
                && !org.telegram.ventrygram.Port120.ghost(makuSlot, "ghostMarkRead");''')
    return once(source, '''                    getLocationController().markLiveLoactionsAsRead(dialogId);
                    if (markAsReadRunnable == null) {
                        markAsReadRunnable = () -> {
                            getLocationController().markLiveLoactionsAsRead(dialogId);
                            if (isPaused || markAsReadRunnable == null) {
                                return;
                            }
                            AndroidUtilities.runOnUIThread(markAsReadRunnable, 5000);
                        };
                        AndroidUtilities.runOnUIThread(markAsReadRunnable, 5000);
                    }''', '''                    if (!makuCanRead.getAsBoolean()) return;
                    if (markAsReadRunnable != null) {
                        AndroidUtilities.cancelRunOnUIThread(markAsReadRunnable);
                    }
                    markAsReadRunnable = new Runnable() {
                        @Override public void run() {
                            if (markAsReadRunnable != this) return;
                            if (!makuCanRead.getAsBoolean()) {
                                markAsReadRunnable = null;
                                return;
                            }
                            if (isPaused) return;
                            getLocationController().markLiveLoactionsAsRead(dialog_id);
                            AndroidUtilities.runOnUIThread(this, 5000);
                        }
                    };
                    markAsReadRunnable.run();''')


def emoji(source):
    # Keep rendering and haptics local. Only the outbound 500 ms tap batch needs a gate.
    anchor = 'if (sendTap && !isPremiumSticker && UserConfig.getInstance(currentAccount).clientUserId != dialogId) {'
    source = once(source, anchor, '''if (sendTap && !isPremiumSticker && UserConfig.getInstance(currentAccount).clientUserId != dialogId
                        && makuAllowTaps(true)) {''')
    source = once(source, '''                    AndroidUtilities.runOnUIThread(sentInteractionsRunnable = () -> {
                        sendCurrentTaps();
                        sentInteractionsRunnable = null;
                    }, 500);''', '''                    AndroidUtilities.runOnUIThread(sentInteractionsRunnable = new Runnable() {
                        @Override public void run() {
                            if (sentInteractionsRunnable != this) return;
                            sentInteractionsRunnable = null;
                            sendCurrentTaps();
                        }
                    }, 500);''')
    source = once(source, '''    private void sendCurrentTaps() {
        if (lastTappedMsgId == 0) {''', '''    private long makuTapOwner;
    private int makuTapGeneration;

    private void makuDiscardTaps() {
        if (sentInteractionsRunnable != null) {
            AndroidUtilities.cancelRunOnUIThread(sentInteractionsRunnable);
            sentInteractionsRunnable = null;
        }
        clearSendingInfo();
        makuTapOwner = 0;
    }

    private boolean makuAllowTaps(boolean recording) {
        final long owner = UserConfig.getInstance(currentAccount).getClientUserId();
        final int generation = org.telegram.ventrygram.Port120.activityGeneration(currentAccount);
        if (owner <= 0 || currentAccount != UserConfig.selectedAccount
                || org.telegram.ventrygram.Port120.ghost(currentAccount, "hideActivity")) {
            makuDiscardTaps();
            return false;
        }
        if (owner != makuTapOwner || generation != makuTapGeneration) {
            makuDiscardTaps();
            if (!recording) return false;
            makuTapOwner = owner;
            makuTapGeneration = generation;
        }
        return true;
    }

    private void sendCurrentTaps() {
        if (lastTappedMsgId == 0 || !makuAllowTaps(false)) {''')
    anchor = '    public void onDetachedFromWindow() {\n        attached = false;'
    source = once(source, anchor, anchor + '\n        makuDiscardTaps();')
    anchor = '    public void setAccount(int currentAccount) {'
    return once(source, anchor, anchor + '\n        if (this.currentAccount != currentAccount) makuDiscardTaps();')


def apply(root):
    for path, edit in (('messenger/LocationController.java', location),
                       ('ui/LocationActivity.java', map_screen),
                       ('ui/EmojiAnimationsOverlay.java', emoji)):
        file = root / JAVA / path
        file.write_text(edit(file.read_text(encoding='utf-8')), encoding='utf-8')
