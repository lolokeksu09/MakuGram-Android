# SPDX-License-Identifier: GPL-3.0-only
"""Use the same bounded wordmark with the story strip open or collapsed."""
from features120 import JAVA, once


MEMBERS = '''    private boolean ventryMainChats() {
        return !onlySelect && folderId == 0 && communityId == 0 && searchString == null
                && initialDialogsType == DIALOGS_TYPE_DEFAULT;
    }

    private boolean ventryChatsStyled() {
        return ventryMainChats() && org.telegram.makugram.VentryStyle.chats(currentAccount);
    }

    private int ventryComposeColor(int key) {
        if (ventryChatsStyled()) {
            final boolean dark = resourceProvider != null ? resourceProvider.isDark() : Theme.isCurrentThemeDark();
            if (key == Theme.key_chats_actionIcon) return dark ? 0xff101521 : 0xffffffff;
            if (key == Theme.key_featuredStickers_addButton || key == Theme.key_featuredStickers_addButtonPressed) {
                final int accent = org.telegram.makugram.VentryStyle.accent(currentAccount, dark);
                return key == Theme.key_featuredStickers_addButton ? accent
                        : ColorUtils.blendARGB(accent, dark ? 0xffffffff : 0xff000000, 0.14f);
            }
        }
        return Theme.getColor(key, resourceProvider);
    }

    // Keep the original bounds, tint and overlay animation. No re-setting the title on
    // resume: doing so can replace an active connection status or an emoji drawable.
    private final class VentryWordmark extends Drawable {
        private final Drawable original;
        private final android.graphics.Paint ink = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final float baseline;

        VentryWordmark(Drawable original) {
            this.original = original;
            ink.setColor(0xffffffff);
            ink.setTypeface(AndroidUtilities.bold());
            ink.setTextAlign(android.graphics.Paint.Align.CENTER);
            ink.setLetterSpacing(-0.034f);
            ink.setTextSize(getIntrinsicHeight() * 0.84f);
            float width = ink.measureText("VentryGram");
            if (width > getIntrinsicWidth()) ink.setTextSize(ink.getTextSize() * getIntrinsicWidth() / width);
            baseline = -(ink.ascent() + ink.descent()) * 0.5f;
        }

        @Override public int getIntrinsicWidth() { return original.getIntrinsicWidth(); }
        @Override public int getIntrinsicHeight() { return original.getIntrinsicHeight(); }
        @Override protected void onBoundsChange(android.graphics.Rect bounds) { original.setBounds(bounds); }
        @Override public void setAlpha(int alpha) { original.setAlpha(alpha); ink.setAlpha(alpha); invalidateSelf(); }
        @Override public void setColorFilter(android.graphics.ColorFilter filter) {
            original.setColorFilter(filter);
            ink.setColorFilter(filter);
            invalidateSelf();
        }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        @Override public void draw(android.graphics.Canvas canvas) {
            if (ventryChatsStyled()) {
                android.graphics.Rect r = getBounds();
                canvas.drawText("VentryGram", r.exactCenterX(), r.exactCenterY() + baseline, ink);
            } else {
                original.draw(canvas);
            }
        }
    }

'''


def dialogs(source):
    source = once(source, '    private Drawable logoDrawable;', MEMBERS + '    private Drawable logoDrawable;')
    source = once(source,
        '                logoDrawable = context.getResources().getDrawable(R.drawable.telegram_logo_2).mutate();',
        '''                logoDrawable = context.getResources().getDrawable(R.drawable.telegram_logo_2).mutate();
                if (ventryMainChats()) logoDrawable = new VentryWordmark(logoDrawable);''')
    source = once(source, 'new SpannableStringBuilder(getString(R.string.AppName))',
                  'new SpannableStringBuilder(ventryChatsStyled() ? "VentryGram" : getString(R.string.AppName))')
    source = once(source, 'floatingButton3 = new FragmentFloatingButton(context, resourceProvider);',
                  '''floatingButton3 = new FragmentFloatingButton(context,
                ventryMainChats() ? this::ventryComposeColor : resourceProvider);''')
    source = once(source, '        contentView.addView(dialogStoriesCell, LayoutHelper.createFrame(',
                  '''        if (ventryMainChats()) {
            dialogStoriesCell.setVentryLogo(new VentryWordmark(context.getResources().getDrawable(R.drawable.telegram_logo_2).mutate()));
        }
        contentView.addView(dialogStoriesCell, LayoutHelper.createFrame(''')
    return once(source,
        '''        listViewTick();
        if (dialogStoriesCell != null) {
            dialogStoriesCell.onResume();''',
        '''        listViewTick();
        if (ventryMainChats()) {
            if (floatingButton3 != null) floatingButton3.updateColors();
            if (actionBar != null && actionBar.getTitleTextView() != null) actionBar.getTitleTextView().invalidate();
            if (dialogStoriesCell != null) dialogStoriesCell.refreshVentryLogo(ventryChatsStyled());
        }
        if (dialogStoriesCell != null) {
            dialogStoriesCell.onResume();''')


def stories(source):
    return once(source, '    ImageView telegramLogoView;', '''    ImageView telegramLogoView;

    public void setVentryLogo(android.graphics.drawable.Drawable logo) {
        telegramLogoView.setImageDrawable(logo);
        telegramLogoView.setColorFilter(getTextLogoColor(), PorterDuff.Mode.MULTIPLY);
    }

    public void refreshVentryLogo(boolean styled) {
        telegramLogoView.setContentDescription(styled ? "VentryGram" : getString(R.string.AppName));
        telegramLogoView.invalidate();
    }''')


def apply(root):
    ui = root / JAVA / 'ui'
    files = {ui / 'DialogsActivity.java': dialogs, ui / 'Stories/DialogStoriesCell.java': stories}
    updates = {p: edit(p.read_text(encoding='utf-8')) for p, edit in files.items()}
    for path, data in updates.items():
        path.write_text(data, encoding='utf-8')
