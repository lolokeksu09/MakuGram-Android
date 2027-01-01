# SPDX-License-Identifier: GPL-3.0-only
"""Install the optional, account-bound Studio finish after visual3 and ventry_native."""
import re

from features120 import JAVA, once

STYLE = 'org.telegram.ventrygram.VentryStyle'
# Roles are in VentryStyle.palette order. No blanket tint on avatar, warning or service icons.
GROUPS = (
    "windowBackgroundWhite actionBarDefault",
    "windowBackgroundGray graySection",
    "windowBackgroundWhiteBlackText actionBarDefaultTitle actionBarDefaultIcon actionBarDefaultSearch "
    "chats_name chats_nameArchived chats_nameMessage chats_nameMessage_threeLines",
    "windowBackgroundWhiteGrayText windowBackgroundWhiteGrayText2 windowBackgroundWhiteGrayText3 "
    "windowBackgroundWhiteGrayText4 windowBackgroundWhiteGrayText5 windowBackgroundWhiteGrayText6 "
    "windowBackgroundWhiteGrayText7 windowBackgroundWhiteGrayText8 windowBackgroundWhiteGrayIcon "
    "windowBackgroundWhiteHintText actionBarDefaultSubtitle actionBarDefaultSearchPlaceholder "
    "chats_message chats_messageArchived chats_message_threeLines chats_date chats_pinnedIcon chats_muteIcon",
    "windowBackgroundWhiteBlueText windowBackgroundWhiteBlueIcon windowBackgroundWhiteBlueHeader "
    "windowBackgroundWhiteValueText chats_attachMessage chats_actionMessage chats_date_bold",
)


def theme(source):
    checks = []
    for role, names in enumerate(GROUPS):
        keys = ['key_' + name for name in names.split()]
        for key in keys:
            if 'int ' + key + ' ' not in source:
                raise ValueError(f'Unexpected theme table, missing {key}')
        condition = ' ||\n                    '.join('key == ' + key for key in keys)
        checks.append(f'''            if ({condition}) {{
                return {STYLE}.themeColor(studioAccount, ventryBase, currentTheme.isDark(), {role});
            }}''')
    source = once(source, '        return ventryBase;', f'''        final int studioAccount = org.telegram.messenger.UserConfig.selectedAccount;
        if (currentTheme != null && {STYLE}.custom(studioAccount)) {{
{chr(10).join(checks)}
        }}
        return ventryBase;''')
    # Cached static Paint objects must also follow returning from Studio or switching accounts.
    anchor = '    public static void refreshThemeColors(boolean bg, boolean messages) {'
    return once(source, anchor, f'''    private static long ventryAppliedStyle;

    public static boolean refreshVentryStyleIfChanged() {{
        if (currentTheme == null || ventryAppliedStyle == {STYLE}.themeStamp()) return false;
        refreshThemeColors(false, true);
        return true;
    }}

{anchor}
        ventryAppliedStyle = {STYLE}.themeStamp();''')


def dialogs(source):
    anchor = '        org.telegram.ventrygram.VentryStyle.activate(currentAccount);\n        if (viewPages != null) for (ViewPage ventryPage : viewPages) {'
    return once(source, anchor, '''        org.telegram.ventrygram.VentryStyle.activate(currentAccount);
        final boolean studioRefresh = Theme.refreshVentryStyleIfChanged();
        if (viewPages != null) for (ViewPage ventryPage : viewPages) {
            if (studioRefresh && ventryPage != null && ventryPage.listView != null) {
                ventryPage.listView.requestLayout();
                ventryPage.listView.invalidate();
            }''')


def cell(source):
    source = once(source, '    private int ventryPinTint;', '''    private int ventryPinTint;
    private int ventryRadius, ventryDiameter;''')
    source = once(source, '        if (ventryPinTint != nextPinTint) {', f'''        final int nextRadius = nextPinTint == 0 ? 28 : {STYLE}.radius(currentAccount, 17);
        final int nextDiameter = nextPinTint == 0 ? 0 : {STYLE}.avatar(currentAccount, 0);
        if (ventryPinTint != nextPinTint || ventryRadius != nextRadius || ventryDiameter != nextDiameter) {{
            if (ventryDiameter != nextDiameter) updateLayout = true;
            ventryRadius = nextRadius;
            ventryDiameter = nextDiameter;''')
    source = once(source, 'avatarImage.setRoundRadius(dp(ventryPinTint != 0 ? 17 : 28));',
                  'avatarImage.setRoundRadius(dp(nextRadius));')
    source = once(source, 'avatarRadius = dp(ventryPinTint != 0 ? 17 : 28);',
                  f'avatarRadius = dp(ventryPinTint != 0 ? {STYLE}.radius(currentAccount, 17) : 28);')
    anchor = '''        if (makuCompactLayout) {
            final int size = dp(org.telegram.ventrygram.CompactDialogPolicy.avatarDp(useForceThreeLines || SharedConfig.useThreeLinesLayout));'''
    source = once(source, anchor, '''        if (!makuCompactLayout && ventryDiameter > 0 && ventryRegularAvatar && !isTopic
                && customDialog == null && !isFolderCell()) {
            float inset = (storyParams.originalAvatarRect.width() - dp(ventryDiameter)) / 2f;
            storyParams.originalAvatarRect.inset(inset, inset);
        }
''' + anchor)
    source, count = re.subn(r'\b(countAnimator|reactionsMentionsAnimator|statusDrawableAnimator)\.setDuration\((220|150|430)\);',
                            rf'\1.setDuration({STYLE}.duration(currentAccount, \2));', source)
    if count != 6:
        raise ValueError('Unexpected DialogCell animation anchors')
    return source


def apply(root):
    ui = root / JAVA / 'ui'
    for name, patch in [('ActionBar/Theme.java', theme), ('Cells/DialogCell.java', cell),
                        ('DialogsActivity.java', dialogs)]:
        path = ui / name
        path.write_text(patch(path.read_text(encoding='utf-8')), encoding='utf-8')
