# SPDX-License-Identifier: GPL-3.0-only
"""Studio 3.0 native layout. Applied to pinned, staged sources via design20."""
from features120 import JAVA, once

STYLE = 'org.telegram.makugram.VentryStyle'
ACCOUNT = 'org.telegram.messenger.UserConfig.selectedAccount'
COMPACT = 'org.telegram.makugram.CompactDialogPolicy'


def repeated(source, anchor, replacement, expected):
    if source.count(anchor) != expected:
        raise ValueError(f'Unexpected Studio anchor: {anchor}')
    return source.replace(anchor, replacement)


def bubbles(source):
    # The geometry, selection, shadows and cache keys must see the same value.
    source = repeated(source, 'SharedConfig.bubbleRadius', 'ventryBubbleRadius()', 10)
    # In this pinned class getCurrentColor reads only the four gradient keys. Keep
    # per-dialog resources and Telegram's theme editor intact. Do not edit the color table.
    mark = '        return resourcesProvider != null ? resourcesProvider.getCurrentColor(key) : Theme.getCurrentColor(key);'
    source = once(source, mark, f'''        if (resourcesProvider == null && !themePreview && {STYLE}.custom({ACCOUNT})) return 0;
{mark}''')
    mark = '    public Drawable getBackgroundDrawable() {'
    return once(source, mark, f'''    private int ventryBubbleRadius() {{
        if (themePreview || currentType == TYPE_PREVIEW) return SharedConfig.bubbleRadius;
        return {STYLE}.bubble({ACCOUNT}, isOut, SharedConfig.bubbleRadius);
    }}

{mark}''')


def message(source):
    source = repeated(source, 'SharedConfig.bubbleRadius', 'ventryBubbleRadius()', 49)
    mark = '    public int getChecksX() {'
    source = once(source, mark, f'''    private int ventryBubbleRadius() {{
        if (currentMessageObject == null || currentMessageObject.preview) return SharedConfig.bubbleRadius;
        return {STYLE}.bubble(currentAccount, currentMessageObject.isOutOwner(), SharedConfig.bubbleRadius);
    }}

{mark}''')
    # Reuse the stock item decoration for album top rows. Extra gaps between photos
    # inside an album would tear the group apart and move touch targets.
    source = once(source, '''        if (currentMessageObject == null || !isCompactMode() || currentPosition != null && (currentPosition.flags & MessageObject.POSITION_FLAG_TOP) == 0) {
            return 0;
        }''', f'''        if (currentMessageObject == null || currentPosition != null && (currentPosition.flags & MessageObject.POSITION_FLAG_TOP) == 0) {{
            return 0;
        }}
        final int ventryGap = currentMessageObject.preview ? 0 : dp({STYLE}.spacing(currentAccount));
        if (!isCompactMode()) return ventryGap;''')
    return once(source, 'return base + (isCompactIn() && !pinnedTop && !compactAfterOwn ?',
                'return ventryGap + base + (isCompactIn() && !pinnedTop && !compactAfterOwn ?')


def compact_lines(source):
    # Keep the name, lock, time, checks and badges on the same baseline. The
    # compact row still has a full line available for the native message text.
    source = once(source, '    private boolean ventryTight;', '''    private boolean ventryTight;
    private int ventryHeaderShift() {
        if (!makuCompactLayout) return 0;
        return dp((useForceThreeLines || SharedConfig.useThreeLinesLayout ? 0 : 5) + (ventryTight ? 2 : 0));
    }''')
    source = once(source, 'if (makuCompactLayout) messageTop = dp(useForceThreeLines || SharedConfig.useThreeLinesLayout ? 36 : 34);',
                  '''if (makuCompactLayout) {
            messageTop = dp((useForceThreeLines || SharedConfig.useThreeLinesLayout ? 36 : 33) - (ventryTight ? 3 : 0));
            int shift = ventryHeaderShift();
            timeTop -= shift;
            checkDrawTop -= shift;
            for (int i = 0; i < thumbsCount; i++) thumbImage[i].setImageY(messageTop);
        }''')
    source = once(source, 'setDrawableBounds(Theme.dialogs_lockDrawable, nameLockLeft, nameLockTop);',
                  'setDrawableBounds(Theme.dialogs_lockDrawable, nameLockLeft, nameLockTop - ventryHeaderShift());')
    # The verified, premium, bot, mute and scam badges keep their native offsets.
    for sizes, count in [('10 : 14', 1), ('12.5f : 15.5f', 3), ('13.5f : 16.5f', 1), ('12 : 15', 1)]:
        symbol = f'dp(useForceThreeLines || SharedConfig.useThreeLinesLayout ? {sizes})'
        source = repeated(source, symbol, symbol + ' - ventryHeaderShift()', count)
    source = once(source, 'float muteY = dp(SharedConfig.useThreeLinesLayout ? 13.5f : 17.5f);',
                  'float muteY = dp(SharedConfig.useThreeLinesLayout ? 13.5f : 17.5f) - ventryHeaderShift();')
    return once(source, '                    canvas.translate(0, top);\n                }\n                for (int i = 0; i < thumbsCount; ++i) {',
                '                    if (!makuCompactLayout) canvas.translate(0, top);\n                }\n                for (int i = 0; i < thumbsCount; ++i) {')


def cell(source):
    # DialogCell shares Telegram's text paints with other screens. Cache a local copy
    # for the optional subtitle size and follow the live color during transitions.
    source = once(source, '    private TextPaint currentMessagePaint;', '''    private TextPaint currentMessagePaint;
    private TextPaint ventrySubtitle, ventrySubtitleBase;
    private int ventrySize, ventryGap;

    private boolean ventryListRow() {
        return isDialogCell && !isTopic && !isSavedDialogCell && !isShareToStoryCell
                && !inPreviewMode && customDialog == null;
    }''')
    mark = '        boolean compact = makuCompactEligible();'
    source = once(source, mark, mark + f'''
        int detailSize = ventryListRow() ? {STYLE}.previewSize(currentAccount) : 0;
        int rowGap = ventryListRow() ? {STYLE}.rowGap(currentAccount) : 0;
        if (detailSize != ventrySize || rowGap != ventryGap) {{
            ventrySize = detailSize;
            ventryGap = rowGap;
            makuCompactLayoutDirty = true;
            updateLayout = true;
        }}''')
    mark = '            CharSequence messageStringFinal;'
    source = once(source, mark, mark + '''
            if (ventrySize != 0 && currentMessagePaint != null && currentDialogFolderId == 0) {
                if (ventrySubtitle == null) ventrySubtitle = new TextPaint();
                ventrySubtitleBase = currentMessagePaint;
                ventrySubtitle.set(ventrySubtitleBase);
                ventrySubtitle.setTextSize(dp(ventrySize));
                currentMessagePaint = ventrySubtitle;
            }''')
    mark = '                    int oldAlpha = messageLayout.getPaint().getAlpha();'
    source = once(source, mark, '''                    if (messageLayout.getPaint() == ventrySubtitle && ventrySubtitleBase != null) {
                        ventrySubtitle.setColor(ventrySubtitleBase.getColor());
                        ventrySubtitle.linkColor = ventrySubtitleBase.linkColor;
                    }
''' + mark)
    source = once(source, 'height = dp(useForceThreeLines || SharedConfig.useThreeLinesLayout ? 86 : 91);',
                'height = dp((useForceThreeLines || SharedConfig.useThreeLinesLayout ? 86 : 91) + ventryGap);')
    source = once(source, 'int height = dp(useForceThreeLines || SharedConfig.useThreeLinesLayout ? heightThreeLines : heightDefault);',
                'int height = dp((useForceThreeLines || SharedConfig.useThreeLinesLayout ? heightThreeLines : heightDefault) + ventryGap);')
    source = repeated(source, STYLE + '.radius(currentAccount, 17)', STYLE + '.portraitRadius(currentAccount, 17)', 2)
    source = once(source, f'{COMPACT}.heightDp(useForceThreeLines || SharedConfig.useThreeLinesLayout)',
                  f'{COMPACT}.heightDp(useForceThreeLines || SharedConfig.useThreeLinesLayout, {STYLE}.tight(currentAccount)) + ventryGap')
    old = f'{COMPACT}.avatarDp(useForceThreeLines || SharedConfig.useThreeLinesLayout)'
    source = once(source, old, f'{STYLE}.compactAvatar(currentAccount, {old})')
    # A density-only change also invalidates cached text positions in a recycled row.
    source = once(source, '    private int ventryRadius, ventryDiameter;', '''    private int ventryRadius, ventryDiameter;
    private boolean ventryTight;''')
    source = once(source, '        if (makuCompactLayout != compact) {', f'''        boolean tightNow = compact && {STYLE}.tight(currentAccount);
        if (makuCompactLayout != compact || tightNow != ventryTight) {{
            ventryTight = tightNow;''')
    source = compact_lines(source)
    source = once(source, '''            countTop -= dp(4);
            errorTop -= dp(4);
            pinTop -= dp(4);''','''            int rowShift = dp(ventryTight ? 8 : 4);
            countTop -= rowShift;
            errorTop -= rowShift;
            pinTop -= rowShift;''')
    return once(source, 'if (makuCompactLayout) y -= dp(4);',
                'if (makuCompactLayout) y -= dp(ventryTight ? 8 : 4);')


def adapter(source):
    # Keep scroll estimates, the archive, and the final spacer in sync. Addition
    # must happen before dp() to avoid accumulating rounding errors at 442 dpi.
    for base, count in [('SharedConfig.useThreeLinesLayout ? 76 : 70', 4),
                        ('SharedConfig.useThreeLinesLayout ? 86 : 91', 2)]:
        source = repeated(source, base, f'({base}) + {STYLE}.rowGap(currentAccount)', count)
    old = f'{COMPACT}.heightDp(SharedConfig.useThreeLinesLayout)'
    return repeated(source, old, f'{COMPACT}.heightDp(SharedConfig.useThreeLinesLayout, {STYLE}.tight(currentAccount)) + {STYLE}.rowGap(currentAccount)', 4)


def tabs(source):
    # Only main tabs, never attachment bots. Keep each label in the accessibility tree.
    source = repeated(source, '        tab.textView.setText(LocaleController.getString(stringRes));', '''        tab.ventryMainTab = true;
        tab.textView.setText(LocaleController.getString(stringRes));''', 2)
    mark = '    private boolean needUpdateBackupViewColor;'
    source = once(source, mark, mark + '''
    private boolean ventryMainTab;
    private int ventryNavMode = -1;''')
    source = once(source, '        final float viewWidth = hasVisualWidth ? visualWidth : getWidth();',
                  f'''        if (ventryMainTab && ventryNavMode != {STYLE}.navigation({ACCOUNT})) {{
            applyColors();
        }}
        final float viewWidth = hasVisualWidth ? visualWidth : getWidth();''')
    source = once(source, '''        imageView.setTranslationY(lift);
        if (backupImageView != null) backupImageView.setTranslationY(lift);''', f'''        float offset = lift;
        if (ventryMainTab) {{
            ventryNavMode = {STYLE}.navigation({ACCOUNT});
            float label = ventryNavMode == 0 ? 1f : ventryNavMode == 1 ? 0f : isSelectedAnimator.getFloatValue();
            textView.setAlpha(label);
            if (getContentDescription() == null) setContentDescription(textView.getText());
            textView.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            offset += (1f - label) * dp(7);
        }}
        imageView.setTranslationY(offset);
        if (backupImageView != null) backupImageView.setTranslationY(offset);''')
    return once(source, 'final float cy = dpf2(10);',
                'final float cy = dpf2(10) + (ventryMainTab ? (1f - textView.getAlpha()) * dp(7) : 0);')


def intro(source):
    # Preserve the upstream GL surface and the onboarding pager for pages 2–6.
    mark = '        frameLayout2.addView(textureView, LayoutHelper.createFrame(ICON_WIDTH_DP, ICON_HEIGHT_DP, Gravity.CENTER));'
    source = once(source, mark, mark + '''
        textureView.setAlpha(0f);
        android.widget.ImageView ventryMark = new android.widget.ImageView(context);
        ventryMark.setImageResource(R.drawable.ventry_mark);
        ventryMark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        frameLayout2.addView(ventryMark, LayoutHelper.createFrame(134, 134, Gravity.CENTER));
        if (android.os.Build.VERSION.SDK_INT < 26 || android.animation.ValueAnimator.areAnimatorsEnabled()) {
            ventryMark.setScaleX(.83f);
            ventryMark.setScaleY(.83f);
            ventryMark.animate().scaleX(1f).scaleY(1f).setDuration(380)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        }''')
    mark = '                bottomPages.setPageOffset(position, positionOffset);'
    source = once(source, mark, mark + '''
                float reveal = position == 0 ? Math.min(1f, 1.65f * positionOffset) : 1f;
                ventryMark.setAlpha(1f - reveal);
                textureView.setAlpha(reveal);''')
    source = once(source, 'startMessagingButtonBackground.setColors(new int[]{getThemedColor(Theme.key_featuredStickers_addButton), getThemedColor(Theme.key_featuredStickers_addButton2)});',
                  'startMessagingButtonBackground.setColors(new int[]{0xff234bd6, 0xff4860dd});')
    return once(source, 'startMessagingButtonBackground.setColors(new int[]{buttonColor1, buttonColor2});',
                'startMessagingButtonBackground.setColors(new int[]{0xff234bd6, 0xff4860dd});')


def profile(source):
    mark = '    private int getHeaderOnlyExtraHeight() {'
    source = once(source, mark, f'''    private boolean ventryCompactHeader() {{
        return myProfile && {STYLE}.miniProfile(currentAccount);
    }}

{mark}
        if (ventryCompactHeader()) return dp(130);''')
    for literal in ('lerp(42, 96, diff)', 'lerp(intoSize, 96, diff)', 'lerp(96 / 42f, 138 / 42f,'):
        replacement = literal.replace('96', '(ventryCompactHeader() ? 74 : 96)')
        source = once(source, literal, replacement)
    return once(source, f'{STYLE}.radius(currentAccount, 25)', f'{STYLE}.profileRadius(currentAccount, 25)')


def apply(root):
    import studio32, studio33
    ui = root / JAVA / 'ui'
    for name, patch in [('ActionBar/MessageDrawable', bubbles), ('Cells/ChatMessageCell', message),
                        ('Cells/DialogCell', cell), ('Adapters/DialogsAdapter', adapter),
                        ('Components/glass/GlassTabView', tabs),
                        ('Components/glass/GlassTabView', studio32.icons), ("MainTabsActivity", studio33.glass),
                        ("MainTabsActivity", studio32.bar),
                        ('IntroActivity', intro), ('ProfileActivity', profile)]:
        path = ui / (name + '.java')
        path.write_text(patch(path.read_text(encoding='utf-8')), encoding='utf-8')
