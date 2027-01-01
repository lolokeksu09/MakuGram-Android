# SPDX-License-Identifier: GPL-3.0-only
"""Personal profile accents, applied after visual3 without overriding Telegram peer themes."""
from features120 import once


def profile(source):
    source = once(source, 'return dp(org.telegram.ventrygram.VentryStyle.profile(currentAccount) ? 25 : 50);',
                  'return dp(ventryProfileAccent() != 0 ? 25 : 50);')
    source = once(source, '''    public int getThemedColor(int key) {
        if ((key == Theme.key_profile_actionBackground || key == Theme.key_windowBackgroundWhiteBlueText)
                && org.telegram.ventrygram.VentryStyle.profile(currentAccount)) {
            return org.telegram.ventrygram.VentryStyle.accent(currentAccount);
        }''', '''    private int ventryProfileAccent() {
        if (!myProfile || peerColor != null || !org.telegram.ventrygram.VentryStyle.profile(currentAccount)) return 0;
        return org.telegram.ventrygram.VentryStyle.accent(currentAccount, Theme.isCurrentThemeDark());
    }

    public int getThemedColor(int key) {
        if (key == Theme.key_windowBackgroundWhiteBlueText || key == Theme.key_profile_actionBackground) {
            final int accent = ventryProfileAccent();
            if (accent != 0) return key == Theme.key_profile_actionBackground
                    ? org.telegram.ventrygram.VentryStyle.accent(currentAccount, false) : accent;
        }''')
    # Reuse the native cached gradient and glass pipeline. The selected tint never
    # overwrites the user's server-side color, default button color or peer animations.
    source = once(source, '''        private void updateBackgroundPaint() {
            final int color1 = color1Animated.set(this.color1);
            final int color2 = color2Animated.set(this.color2);''',
                  '''        private int ventryActionTint(int accent) {
            return accent == 0 ? btnColor : Theme.multAlpha(accent, .20f);
        }

        private void updateBackgroundPaint(int accent) {
            final int color1 = accent == 0 ? color1Animated.set(this.color1) : currentColor;
            final int color2 = accent == 0 ? color2Animated.set(this.color2)
                    : ColorUtils.blendARGB(currentColor, accent, .18f);
            final int actionTint = ventryActionTint(accent);''')
    for receiver in ('actionsView.setActionsColor', 'musicView.setButtonColor', 'buttonsGlass.setButtonColor'):
        source = once(source, receiver + '(btnColor, hasColorById);', receiver + '(actionTint, hasColorById);')
    source = once(source, 'buttonsGlass.setButtonColor(topView.btnColor, topView.hasColorById);',
                  'buttonsGlass.setButtonColor(topView.ventryActionTint(ventryProfileAccent()), topView.hasColorById);')
    source = once(source, '''                updateBackgroundPaint();
                final float progressToGradient = (playProfileAnimation == 0 ? 1f : avatarAnimationProgress) * hasColorAnimated.set(hasColorById);''',
                  '''                final int profileAccent = hasColorById ? 0 : ventryProfileAccent();
                updateBackgroundPaint(profileAccent);
                final float progressToGradient = (playProfileAnimation == 0 ? 1f : avatarAnimationProgress)
                        * (profileAccent != 0 ? 1f : hasColorAnimated.set(hasColorById));''')
    return source
