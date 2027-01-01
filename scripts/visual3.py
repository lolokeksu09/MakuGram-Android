# SPDX-License-Identifier: GPL-3.0-only
"""VentryGram. Extend the existing Android views without replacing their controllers."""
from features120 import JAVA, once


def profile(source):
    source = once(source, '''        return dp(50);
    }

    private void updateTtlIcon()''', '''        return dp(org.telegram.ventrygram.VentryStyle.profile(currentAccount) ? 25 : 50);
    }

    private void updateTtlIcon()''')
    return once(source, '''    public int getThemedColor(int key) {
        return Theme.getColor(key, resourcesProvider);''', '''    public int getThemedColor(int key) {
        if ((key == Theme.key_profile_actionBackground || key == Theme.key_windowBackgroundWhiteBlueText)
                && org.telegram.ventrygram.VentryStyle.profile(currentAccount)) {
            return org.telegram.ventrygram.VentryStyle.accent(currentAccount);
        }
        return Theme.getColor(key, resourcesProvider);''')


def cell(source):
    # Telegram binds the avatar before the first measurement. Remember whether that binding
    # was for a regular avatar so a newly measured tint never reshapes topic or forum avatars.
    source = once(source, '    private boolean makuCompactLayout;', '''    private int ventryPinTint;
    private boolean ventryRegularAvatar;
    private boolean makuCompactLayout;''')
    source = once(source, '        boolean compact = makuCompactEligible();', '''        boolean compact = makuCompactEligible();
        final int nextPinTint = org.telegram.ventrygram.VentryStyle.pinTint(currentAccount);
        if (ventryPinTint != nextPinTint) {
            ventryPinTint = nextPinTint;
            if (ventryRegularAvatar && !isTopic && customDialog == null) {
                avatarImage.setRoundRadius(dp(ventryPinTint != 0 ? 17 : 28));
            }
            invalidate();
        }''')
    source = once(source, '''            final int avatarRadius;
            if (drawMonoforumAvatar) {''', '''            final int avatarRadius;
            ventryRegularAvatar = false;
            if (drawMonoforumAvatar) {''')
    source = once(source, '                avatarRadius = dp(28);', '''                ventryRegularAvatar = true;
                avatarRadius = dp(ventryPinTint != 0 ? 17 : 28);''')
    # Both original draw calls are disabled in this revision. Restore only the pinned
    # branches, never the archive branches, and keep Telegram's animation alpha.
    for spaces, draw in ((12, 'drawRect(-xOffset, 0, getMeasuredWidth(), getMeasuredHeight() - translateY'),
                         (20, 'drawRoundRect(rect, cornersRadius, cornersRadius')):
        pad = ' ' * spaces
        old_color = 'Theme.getColor(Theme.key_chats_pinnedOverlay, resourcesProvider)'
        paint = f'Theme.dialogs_pinnedPaint.setColor({old_color});'
        alpha = 'Theme.dialogs_pinnedPaint.setAlpha((int) (Theme.dialogs_pinnedPaint.getAlpha() * (1f - rightFragmentOpenedProgress)));'
        call = 'canvas.' + draw + ', Theme.dialogs_pinnedPaint);'
        comment = '//' if spaces == 12 else '// '
        anchor = ('\n' + pad).join([paint, alpha, comment + call])
        new_paint = paint.replace(old_color, 'ventryPinTint != 0 ? ventryPinTint : ' + old_color)
        source = once(source, anchor, ('\n' + pad).join([new_paint, alpha, 'if (ventryPinTint != 0) ' + call]))
    return source


def dialogs(source):
    # Re-read per-account options after returning from Settings, including the floating controls.
    resume = '    public void onResume() {\n        super.onResume();'
    source = once(source, resume, resume + '''
        org.telegram.ventrygram.VentryStyle.activate(currentAccount);
        updateFloatingButtonVisibility(false);''')
    disabled = 'if (org.telegram.ventrygram.VentrySettings.disableStories(org.telegram.messenger.ApplicationLoader.applicationContext, getUserConfig().getClientUserId())) {'
    source = once(source, disabled, '''if (org.telegram.ventrygram.Port120.flag(currentAccount,"v3CleanStories",false)) {
            onlySelfStories = false;
            newVisibility = false;
        } else ''' + disabled)
    source = once(source, 'floatingButton3.setButtonVisible(isVisible, animated);', '''floatingButton3.setButtonVisible(isVisible && (onlySelect ||
                    !org.telegram.ventrygram.Port120.flag(currentAccount,"v3CleanCompose",false)), animated);''')
    return once(source, 'floatingButtonStories.setButtonVisible(isVisible, animated);', '''floatingButtonStories.setButtonVisible(isVisible &&
                    !org.telegram.ventrygram.Port120.flag(currentAccount,"v3CleanStories",false), animated);''')


def search(source):
    return once(source, '''    private boolean hasHints() {
        return !searchWas && !makuHints(currentAccount).isEmpty()''', '''    private boolean hasHints() {
        return !searchWas && !org.telegram.ventrygram.Port120.flag(currentAccount,"v3CleanSearch",false)
                && !makuHints(currentAccount).isEmpty()''')


def theme(source):
    # Preserve transitions, the default flag and transparency. No preference access on this path.
    return once(source, '        return getColorFromTable(currentColors, key, isDefault);', '''        final int ventryBase = getColorFromTable(currentColors, key, isDefault);
        if ((key == key_windowBackgroundWhite || key == key_windowBackgroundGray || key == key_actionBarDefault)
                && Color.red(ventryBase) < 80 && Color.green(ventryBase) < 80 && Color.blue(ventryBase) < 80
                && org.telegram.ventrygram.VentryStyle.activeBlack() && currentTheme != null && currentTheme.isDark()) {
            return ventryBase & 0xFF000000;
        }
        return ventryBase;''')


PATCHES = {
    'ProfileActivity': profile,
    'Cells/DialogCell': cell,
    'DialogsActivity': dialogs,
    'Adapters/DialogsSearchAdapter': search,
    'ActionBar/Theme': theme,
}


def apply(root):
    changes = {}
    for target, patch in PATCHES.items():
        path = root / JAVA / 'ui' / (target + '.java')
        changes[path] = patch(path.read_text(encoding='utf-8'))
    for path, source in changes.items():
        path.write_text(source, encoding='utf-8')
