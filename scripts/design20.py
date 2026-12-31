# SPDX-License-Identifier: GPL-3.0-only
"""VentryGram 2 — adapt native controls without replacing Telegram's layout or touch handling."""
from features120 import JAVA, once
import studio30

STYLE = 'org.telegram.makugram.VentryStyle'
ACCOUNT = 'org.telegram.messenger.UserConfig.selectedAccount'


def theme(source):
    # Telegram key constants are assigned from a counter, not Java switch constants.
    # Preserve animated/special colors and the alpha of any existing translucent paint.
    rules = [
        ('glass_tabSelected glass_tabSelectedText', STYLE + '.navigationColor(studioAccount, dark)', False),
        ('chats_tabUnreadActiveBackground chats_unreadCounter',
         'accent', False),
        ('chats_unreadCounterMuted chats_tabUnreadUnactiveBackground',
         'androidx.core.graphics.ColorUtils.blendARGB(accent, dark ? 0xff8796ac : 0xff39435f, 0.72f)', False),
        ('chats_unreadCounterText', 'dark ? 0xff09101e : 0xffffffff', False),
        ('actionBarDefaultSubmenuBackground chat_messagePanelBackground', 'paper', True),
        ('chat_inBubble', STYLE + '.bubbleColor(studioAccount, false, dark, paper)', True),
        ('actionBarDefaultSubmenuItem chat_messagePanelText chat_messageTextIn chat_messageTextOut chat_inReplyMessageText chat_outReplyMessageText',
         'ink', True),
        ('chat_outBubble', STYLE + '.bubbleColor(studioAccount, true, dark, androidx.core.graphics.ColorUtils.blendARGB(paper, accent, dark ? 0.14f : 0.09f))', True),
        ('chat_outBubbleSelected chat_inBubbleSelected',
         'androidx.core.graphics.ColorUtils.blendARGB(paper, accent, dark ? 0.25f : 0.18f)', True),
        ('chat_messagePanelCursor chat_messagePanelSend chat_messageLinkIn chat_messageLinkOut '
         'chat_inAudioProgress chat_outAudioProgress chat_messagePanelVoicePressed '
         'actionBarDefaultSubmenuItemIcon chat_inReplyNameText chat_outReplyNameText chat_inReplyLine chat_outReplyLine '
         'chat_inVoiceSeekbarFill chat_outVoiceSeekbarFill chat_inAudioSeekbarFill chat_outAudioSeekbarFill '
         'chat_inPreviewInstantText chat_outPreviewInstantText chat_inInstant chat_outInstant '
         'chat_inReactionButtonText chat_outReactionButtonText chat_inReactionButtonBackground chat_outReactionButtonBackground',
         'accent', True),
        ('chat_inReactionButtonTextSelected chat_outReactionButtonTextSelected',
         'dark ? 0xff09101e : 0xffffffff', True),
        ('chat_inVoiceSeekbar chat_outVoiceSeekbar chat_inAudioSeekbar chat_outAudioSeekbar',
         'androidx.core.graphics.ColorUtils.blendARGB(paper, accent, 0.33f)', True),
        ('chat_messagePanelHint chat_messagePanelIcons chat_inAudioDurationText chat_outAudioDurationText '
         'chat_messagePanelVoiceDuration glass_tabUnselected', 'muted', True),
        ('chat_inAudioTitleText chat_outAudioTitleText chat_inTimeSelectedText chat_outTimeSelectedText', 'ink', True),
        ('chat_inTimeText chat_outTimeText', STYLE + '.clock(studioAccount, muted, dark)', True),
        ('chat_outSentCheck chat_outSentCheckRead', STYLE + '.clock(studioAccount, accent, dark)', True),
    ]
    blocks = []
    for names, expression, custom in rules:
        checks = []
        for name in names.split():
            key = 'key_' + name
            if 'int ' + key + ' ' not in source:
                raise ValueError('Missing theme key ' + key)
            checks.append('key == ' + key)
        expr = ' ||\n                    '.join(checks)
        flag = 'custom' if custom else STYLE + '.chats(studioAccount)'
        prelude = ['final boolean dark = currentTheme.isDark();']
        if 'accent' in expression:
            prelude.append(f'final int accent = {STYLE}.accent(studioAccount, dark);')
        for idx, token in enumerate(('paper', 'backdrop', 'ink', 'muted')):
            if token in expression:
                prelude.append(f'final int {token} = {STYLE}.themeColor(studioAccount, 0xffffffff, dark, {idx});')
        body = '\n                '.join(prelude)
        blocks.append(f'''            if ({flag} && ({expr})) {{
                {body}
                return (ventryBase & 0xff000000) | (({expression}) & 0x00ffffff);
            }}''')
    return once(source, '        return ventryBase;', f'''        if (currentTheme != null) {{
            final boolean custom = {STYLE}.custom(studioAccount);
            if (custom && (key == key_chat_outBubbleGradient1 || key == key_chat_outBubbleGradient2
                    || key == key_chat_outBubbleGradient3 || key == key_chat_outBubbleGradientAnimated)) return 0;
{chr(10).join(blocks)}
        }}
        return ventryBase;''')


def cell(source):
    # Draw inside the unused leading margin. No view, preference read, or layout pass per frame.
    source = once(source, '    private int ventryPinTint;', """    private int ventryPinTint;
    private final android.graphics.Paint ventryUnreadPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);""")
    mark = '        updateHelper.updateAnimationValues();'
    source = once(source, mark, mark + """
        if (isDialogCell && currentDialogFolderId == 0 && !isTopic && customDialog == null
                && drawCount && drawCount2 && !isCounterMuted() && !isHiddenInCommunity
                && !isSelected && translationX == 0 && rightFragmentOpenedProgress == 0 && collapseOffset == 0
                && org.telegram.makugram.VentryStyle.unreadMark(currentAccount)) {
            final float edge = LocaleController.isRTL ? getMeasuredWidth() - dp(4) : dp(1);
            final float center = getMeasuredHeight() * .5f;
            ventryUnreadPaint.setColor(Theme.getColor(Theme.key_chats_unreadCounter, resourcesProvider));
            canvas.drawRoundRect(edge, center - dp(11), edge + dp(3), center + dp(11),
                    dp(2), dp(2), ventryUnreadPaint);
        }""")
    # Inset ordinary row separators only. Keep full separators for the archive.
    mark = '                float y = getMeasuredHeight() - 1 - rightFragmentOffset * rightFragmentOpenedProgress;'
    source = once(source, mark, mark + '''
                final int ventryEnd = left != 0 && ventryPinTint != 0 ? dp(14) : 0;''')
    source = once(source, 'canvas.drawLine(0, y, getMeasuredWidth() - left, y, Theme.dividerPaint);',
                  'canvas.drawLine(ventryEnd, y, getMeasuredWidth() - left, y, Theme.dividerPaint);')
    return once(source, 'canvas.drawLine(left, y, getMeasuredWidth(), y, Theme.dividerPaint);',
                'canvas.drawLine(left, y, getMeasuredWidth() - ventryEnd, y, Theme.dividerPaint);')


def tabs(source):
    source = once(source, '        isSelectedAnimator.setValue(selected, animated);', f'''        final int ventryAccount = {ACCOUNT};
        if (animated && {STYLE}.chats(ventryAccount)) {{
            animated = {STYLE}.duration(ventryAccount, 180) > 0
                    && (android.os.Build.VERSION.SDK_INT < 26 || android.animation.ValueAnimator.areAnimatorsEnabled())
                    && !org.telegram.makugram.VentryTools.lite(ventryAccount);
        }}
        isSelectedAnimator.setValue(selected, animated);''')
    source = once(source, '            paintCounterBackground.setColor(Theme.multAlpha(colorSelected, 0.09f * alpha));', f'''            final int ventryAccount = {ACCOUNT};
            final float opacity = {STYLE}.chats(ventryAccount) ? {STYLE}.glassAlpha(ventryAccount, 42) / 255f : 0.09f;
            paintCounterBackground.setColor(Theme.multAlpha(colorSelected, opacity * alpha));''')
    source = once(source, '            final float r = Math.min(tmpRectF.width(), tmpRectF.height()) / 2f;', f'''            final float half = Math.min(tmpRectF.width(), tmpRectF.height()) / 2f;
            final float r = {STYLE}.chats(ventryAccount)
                    ? Math.min(half, AndroidUtilities.dp({STYLE}.radius(ventryAccount, 18))) : half;''')
    # Use the existing animator clock. No independent animator or layout pass on each frame.
    return once(source, '        imageView.setColorFilter(filter);\n        textView.setTextColor(colorText);', f'''        imageView.setColorFilter(filter);
        textView.setTextColor(colorText);
        final float lift = {STYLE}.chats({ACCOUNT}) ? -AndroidUtilities.dp(2) * isSelectedAnimator.getFloatValue() : 0f;
        imageView.setTranslationY(lift);
        if (backupImageView != null) backupImageView.setTranslationY(lift);''')


def strip(source):
    source = once(source, '            selectorPaint.setColor(Theme.multAlpha(Theme.getColor(Theme.key_glass_tabSelected, resourcesProvider), 0.09f));', f'''            final int account = {ACCOUNT};
            float opacity = {STYLE}.chats(account) ? {STYLE}.glassAlpha(account, 42) / 255f : 0.09f;
            selectorPaint.setColor(Theme.multAlpha(Theme.getColor(Theme.key_glass_tabSelected, resourcesProvider), opacity));''')
    mark = '            final float sHeight = getHeight() - getPaddingTop() - getPaddingBottom();'
    source = once(source, mark, mark + f'''
            final int account = {ACCOUNT};
            final float radius = {STYLE}.chats(account)
                    ? Math.min(sHeight / 2f, AndroidUtilities.dp({STYLE}.radius(account, 18))) : sHeight / 2f;''')
    return once(source, 'sHeight / 2f, sHeight / 2f, selectorPaint);','radius, radius, selectorPaint);')


def intro(source):
    # Leave Telegram's native texture renderer and the language switch intact.
    old = '''        SpannableStringBuilder ssb = new SpannableStringBuilder(LocaleController.getString(R.string.Page1Title));
        ssb.setSpan(new ImageSpan(logoDrawable), 0, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        titles[0] = ssb;'''
    return once(source, old, '''        titles[0] = "VentryGram";
        messages[0] = "ru".equals(LocaleController.getInstance().getCurrentLocale().getLanguage())
                ? "Неофициальный клиент на базе Telegram API. Настройте чаты и оформление под себя."
                : "An unofficial client built with the Telegram API. Make your chats and appearance your own.";''')


def login(source):
    mark = '            titleView.setText(getString(activityMode == MODE_CHANGE_PHONE_NUMBER ? R.string.ChangePhoneNewNumber : R.string.YourNumber));'
    return once(source, mark, mark + '''
            if (activityMode == MODE_LOGIN) {
                titleView.setText("VentryGram");
                titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 22);
                titleView.setLetterSpacing(-0.025f);
                titleView.setCompoundDrawablePadding(dp(7));
                android.graphics.drawable.Drawable badge = context.getResources().getDrawable(R.drawable.ventry_glyph).mutate();
                badge.setBounds(0, 0, dp(26), dp(26));
                titleView.setCompoundDrawablesRelative(badge, null, null, null);
                titleView.setContentDescription("VentryGram. " + getString(R.string.YourNumber));
            }''').replace('''            addView(titleView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL, 32, 0, 32, 0));
            titleView.setOnClickListener(v -> {
                if (lastTitleToast''','''            addView(titleView, LayoutHelper.createFrame(activityMode == MODE_LOGIN ? LayoutHelper.WRAP_CONTENT : LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL, 32, 0, 32, 0));
            titleView.setOnClickListener(v -> {
                if (lastTitleToast''')


def popup(source):
    old = 'windowAnimatorSet.setDuration(150 + 16 * visibleCount);'
    if source.count(old) != 2:
        raise ValueError('Popup animation changed')
    # Reuse the popup clock for a shorter directional rise. Keep animation-end
    # callbacks ordered even if system animators are off and start() completes synchronously.
    source = once(source, '''                animatorSet.start();
                if (itemAnimators == null) {
                    itemAnimators = new ArrayList<>();
                }
                itemAnimators.add(animatorSet);''', '''                if (itemAnimators == null) {
                    itemAnimators = new ArrayList<>();
                }
                itemAnimators.add(animatorSet);
                animatorSet.start();''')
    source = once(source, '                animatorSet.setDuration(180);',
                  f'                animatorSet.setDuration({STYLE}.duration({ACCOUNT}, 180));')
    source = once(source, '        ValueAnimator childtranslations = ValueAnimator.ofFloat(0, 1);',
                  f'''        final boolean studioPopup = {STYLE}.custom({ACCOUNT});
        final int travel = studioPopup ? dp(content.shownFromBottom ? 4 : -4) : dp(-6);
        ValueAnimator childtranslations = ValueAnimator.ofFloat(0, 1);''')
    source = once(source, '                child.setTranslationY((1f - at) * dp(-6));',
                  '''                float offset = 1f - at;
                child.setTranslationY((studioPopup ? offset * offset : offset) * travel);''')
    return source.replace(old, f'windowAnimatorSet.setDuration({STYLE}.duration({ACCOUNT}, 150 + 16 * visibleCount));')


def profile(source):
    source = once(source, 'return dp(ventryProfileAccent() != 0 ? 25 : 50);',
                  f'return dp(ventryProfileAccent() != 0 ? {STYLE}.radius(currentAccount, 25) : 50);')
    return once(source, 'return accent == 0 ? btnColor : Theme.multAlpha(accent, .20f);',
                f'return accent == 0 ? btnColor : Theme.multAlpha(accent, {STYLE}.glassAlpha(currentAccount, 51) / 255f);')


def apply(root):
    for name, patch in (('ActionBar/Theme', theme), ('Cells/DialogCell', cell), ('Components/glass/GlassTabView', tabs),
                        ('MainTabsLayout', strip), ('IntroActivity', intro), ('LoginActivity', login), ('ProfileActivity', profile),
                        ('ActionBar/ActionBarPopupWindow', popup)):
        file = root / JAVA / 'ui' / (name + '.java')
        file.write_text(patch(file.read_text(encoding='utf-8')), encoding='utf-8')
    studio30.apply(root)
