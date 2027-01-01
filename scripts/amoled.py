# SPDX-License-Identifier: GPL-3.0-only
"""Consistent AMOLED colors for the application theme and the chat's own provider."""
from features120 import JAVA, once

STYLE = 'org.telegram.ventrygram.VentryStyle'
# Generate non-boxing lookups. Telegram assigns these keys at runtime.
ROLES = {
    f'{STYLE}.AMOLED_IN': 'chat_inBubble',
    # Plain mode draws incoming messages straight on this surface, with no bubble.
    '0xff000000': 'chat_compact_background',
    '0xff101116': '''chat_messagePanelBackground chat_topPanelBackground chat_compact_actionBackground
        dialogBackground actionBarDefaultSubmenuBackground glass_targetMainTabs chat_emojiPanelBackground''',
    '0xff090a0d': 'dialogBackgroundGray actionBarDefaultSubmenuSeparator',
    f'{STYLE}.AMOLED_OUT': 'chat_outBubble chat_compact_outBackground chat_compact_reactionBackground',
    '0xff181c25': '''chat_inFileBackground chat_outFileBackground chat_inCodeBackground chat_outCodeBackground
        chat_inArticleCodeBackground chat_outArticleCodeBackground chat_inTableBackground chat_outTableBackground
        chat_botKeyboardButtonBackground chat_emojiSearchBackground''',
    '0xff424e66': 'chat_inTableBorder chat_outTableBorder chat_inDivider chat_outDivider',
    '0xff304366': '''chat_inBubbleSelected chat_outBubbleSelected chat_inFileBackgroundSelected chat_outFileBackgroundSelected
        chat_botKeyboardButtonBackgroundPressed''',
    '0xfff6f7fa': '''chat_messageTextIn chat_messageTextOut chat_messagePanelText chat_inReplyMessageText
        chat_outReplyMessageText chat_compact_outReplyText chat_compact_replyText chat_searchPanelText
        chat_inAudioTitleText chat_outAudioTitleText chat_inFileNameText chat_outFileNameText
        chat_compact_actionText chat_compact_actionIcon chat_compact_sideButtonIcon chat_compact_botButtonText
        chat_inContactNameText chat_outContactNameText chat_botKeyboardButtonText chat_emojiPanelTrendingTitle
        dialogTextBlack actionBarDefaultSubmenuItem''',
    'time': 'chat_inTimeText chat_outTimeText chat_compact_inTimeText chat_compact_outTimeText',
    'checks': 'chat_outSentCheck chat_outSentCheckRead chat_compact_outCheck',
    f'{STYLE}.AMOLED_MUTED': '''chat_messagePanelHint chat_messagePanelIcons chat_topPanelClose chat_topPanelMessage
        chat_inTimeSelectedText chat_outTimeSelectedText chat_compact_inAudioDuration
        chat_outViews chat_outViewsSelected chat_inViews chat_inViewsSelected
        chat_compact_outSecondaryText chat_compact_topicSeparatorText chat_outMenu chat_inMenu chat_replyPanelClose
        chat_inAudioDurationText chat_outAudioDurationText chat_messagePanelVoiceDuration
        chat_inReplyMediaMessageText chat_outReplyMediaMessageText chat_inReplyMediaMessageSelectedText
        chat_outReplyMediaMessageSelectedText
        chat_inFileInfoText chat_outFileInfoText chat_inFileInfoSelectedText chat_outFileInfoSelectedText
        chat_inAudioDurationSelectedText chat_outAudioDurationSelectedText chat_inAudioPerformerText chat_outAudioPerformerText
        chat_inAudioPerformerSelectedText chat_outAudioPerformerSelectedText chat_inContactPhoneText chat_outContactPhoneText
        chat_inContactPhoneSelectedText chat_outContactPhoneSelectedText chat_inVenueInfoText chat_outVenueInfoText
        chat_inVenueInfoSelectedText chat_outVenueInfoSelectedText chat_inAdminText chat_outAdminText
        chat_inAdminSelectedText chat_outAdminSelectedText chat_inMenuSelected chat_outMenuSelected
        chat_emojiPanelIcon chat_emojiPanelBackspace chat_emojiPanelEmptyText chat_emojiSearchIcon
        chat_emojiPanelStickerSetName chat_emojiPanelStickerSetNameIcon chat_emojiPanelTrendingDescription
        dialogTextGray dialogTextGray2 dialogTextGray3 dialogTextGray4
        dialogTextHint dialogIcon glass_tabUnselected''',
    'accent': '''chat_messageLinkIn chat_messageLinkOut chat_inReplyNameText chat_outReplyNameText
        chat_topPanelLine chat_topPanelTitle chat_replyPanelLine chat_replyPanelName
        chat_inReplyLine chat_outReplyLine chat_inSiteNameText chat_outSiteNameText
        chat_inForwardedNameText chat_outForwardedNameText chat_messagePanelCursor chat_messagePanelSend
        chat_inReactionButtonText chat_inReactionButtonBackground chat_outReactionButtonText
        chat_outReactionButtonBackground chat_compact_outReplyLine chat_compact_outAccent
        chat_compact_outAccentFill chat_compact_inWaveform chat_compact_reactionText chat_compact_reactionBackgroundSelected
        chat_outSentCheckSelected chat_outSentCheckReadSelected chat_inInstant chat_outInstant
        chat_inPreviewInstantText chat_outPreviewInstantText chat_inInstantSelected chat_outInstantSelected
        chat_inPreviewLine chat_outPreviewLine dialogButton dialogTextLink dialogTextBlue dialogTextBlue2 dialogTextBlue4
        dialogInputFieldActivated actionBarDefaultSubmenuItemIcon
        chat_inContactBackground chat_outContactBackground chat_inLoader chat_outLoader chat_inLoaderSelected chat_outLoaderSelected
        chat_inViaBotNameText chat_outViaBotNameText chat_emojiPanelIconSelected chat_emojiPanelStickerPackSelectorLine
        chat_inVoiceSeekbarFill chat_outVoiceSeekbarFill chat_inAudioSeekbarFill chat_outAudioSeekbarFill''',
    '0xff53637e': '''chat_inVoiceSeekbar chat_outVoiceSeekbar chat_inAudioSeekbar chat_outAudioSeekbar
        chat_inVoiceSeekbarSelected chat_outVoiceSeekbarSelected dialogInputField''',
    '0xff0a1020': '''chat_inReactionButtonTextSelected chat_outReactionButtonTextSelected
        chat_inAudioProgress chat_outAudioProgress chat_inAudioSelectedProgress chat_outAudioSelectedProgress
        chat_inFileProgress chat_outFileProgress chat_inFileProgressSelected chat_outFileProgressSelected
        chat_inMediaIcon chat_outMediaIcon chat_inMediaIconSelected chat_outMediaIconSelected
        chat_inContactIcon chat_outContactIcon chat_compact_reactionTextSelected chat_compact_outAccentIcon''',
    '0x00000000': '''chat_outBubbleGradient1 chat_outBubbleGradient2 chat_outBubbleGradient3
        chat_outBubbleGradientAnimated chat_compact_backgroundGradient''',
}
# The glass toolbar, pinned banner and footer also read these general-purpose keys.
# Scope these overrides to ChatActivity so other screens retain their own colors.
PANELS = {
    '0xff101116': 'windowBackgroundWhite actionBarDefault glass_targetMainTopPanel',
    '0xfff6f7fa': 'windowBackgroundWhiteBlackText actionBarDefaultTitle actionBarDefaultIcon glass_defaultIcon glass_defaultText',
    '0xffbdc4d2': 'windowBackgroundWhiteGrayText windowBackgroundWhiteGrayIcon actionBarDefaultSubtitle',
    'accent': 'windowBackgroundWhiteBlueText windowBackgroundWhiteBlueIcon',
}

def colors(source):
    entries = []
    used = set()
    for roles, table in [(ROLES, 'messages'), (PANELS, 'panels')]:
        for color, names in roles.items():
            for name in names.split():
                key = 'key_' + name
                if 'int ' + key + ' ' not in source or key in used:
                    raise ValueError('Missing or repeated AMOLED key ' + key)
                used.add(key)
                entries.append(f'            {table}[{key}] = {color};')
    return '''
    // Class initialization is deferred until the first AMOLED chat. Never change currentColors.
    private static final class VentryChatPalette {
        static final int accent = 1, time = 3, checks = 4;
        static final int[] messages = new int[colorsCount], panels = new int[colorsCount];
        static {
            java.util.Arrays.fill(messages, UNCHANGED_CHAT_COLOR);
            java.util.Arrays.fill(panels, UNCHANGED_CHAT_COLOR);
''' + '\n'.join(entries) + '''
        }
    }

    public static final int UNCHANGED_CHAT_COLOR = 2;

    public static boolean ventryAmoledChat() {
        return STYLE.darkChatRequested() && currentTheme != null && currentTheme.isDark();
    }

    public static int ventryChatColor(int key, boolean chatPanel) {
        if (!ventryAmoledChat() || key < 0 || key >= colorsCount) return UNCHANGED_CHAT_COLOR;
        int value = VentryChatPalette.messages[key];
        if (value == UNCHANGED_CHAT_COLOR && chatPanel) value = VentryChatPalette.panels[key];
        final int account = org.telegram.messenger.UserConfig.selectedAccount;
        if (key == key_chat_inBubble) return STYLE.bubbleColor(account, false, true, value);
        if (key == key_chat_outBubble || key == key_chat_compact_outBackground)
            return STYLE.bubbleColor(account, true, true, value);
        if (value == VentryChatPalette.accent) return STYLE.accent(account, true);
        if (value == VentryChatPalette.time) return STYLE.clock(account, STYLE.AMOLED_MUTED, true);
        if (value == VentryChatPalette.checks) return STYLE.clock(account, STYLE.accent(account, true), true);
        return value;
    }

'''.replace('STYLE', STYLE)

def theme(source):
    mark = '    public static int getColor(int key, boolean[] isDefault, boolean ignoreAnimation) {'
    source = once(source, mark, colors(source) + mark + '''
        final int ventryChat = ventryChatColor(key, false);
        if (ventryChat != UNCHANGED_CHAT_COLOR) {
            if (isDefault != null) isDefault[0] = false;
            return ventryChat;
        }''')
    return once(source, '    public static int getCurrentColor(int key) {\n        return currentColors.get(key);',
        '''    public static int getCurrentColor(int key) {
        final int ventryChat = ventryChatColor(key, false);
        if (ventryChat != UNCHANGED_CHAT_COLOR) return ventryChat;
        return currentColors.get(key);''')

def chat(source):
    source = once(source, '    public boolean onFragmentCreate() {', f'''    public boolean onFragmentCreate() {{
        {STYLE}.activate(currentAccount);''')
    # Resolve before a stale light per-chat table or intermediate animation color can win.
    start = source.index('    public class ThemeDelegate implements Theme.ResourcesProvider')
    prefix, delegate = source[:start], source[start:]
    delegate = once(delegate, '            return currentColors != null && currentColors.size() > 0 ? isDark : Theme.isCurrentThemeDark();',
        '''            if (Theme.ventryAmoledChat()) return true;
            return currentColors != null && currentColors.size() > 0 ? isDark : Theme.isCurrentThemeDark();''')
    for signature in ('getColor(int key)', 'getCurrentColor(int key, boolean ignoreAnimation)'):
        mark = '        public int ' + signature + ' {'
        delegate = once(delegate, mark, mark + '''
            final int ventryChat = Theme.ventryChatColor(key, true);
            if (ventryChat != Theme.UNCHANGED_CHAT_COLOR) return ventryChat;''')
    return prefix + delegate

def apply(root):
    # Reload following a return from appearance settings, including a direct deep link.
    activity = root / JAVA / 'ui/ChatActivity.java'
    mark = '        org.telegram.ventrygram.VentryTools.rate(chatListView, currentAccount);'
    activity.write_text(once(activity.read_text(encoding='utf-8'), mark, mark + f"""
        {STYLE}.activate(currentAccount);
        boolean ventryLocalChanged = false;
        if (themeDelegate != null && parentThemeDelegate == null) {{
            int local = org.telegram.ventrygram.VentryChatActions.theme(currentAccount, dialog_id);
            ventryLocalChanged = themeDelegate.ventryPreset != local;
            themeDelegate.ventryPreset = local;
        }}
        if ((Theme.refreshVentryStyleIfChanged() || ventryLocalChanged) && chatListView != null) {{
            if (themeDelegate != null) themeDelegate.updateCompactResources();
            chatListView.invalidateViews();
        }}"""), encoding='utf-8')
    for name, patch in [('ActionBar/Theme', theme), ('ChatActivity', chat)]:
        path = root / JAVA / 'ui' / (name + '.java')
        path.write_text(patch(path.read_text(encoding='utf-8')), encoding='utf-8')
