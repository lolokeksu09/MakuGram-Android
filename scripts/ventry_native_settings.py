# SPDX-License-Identifier: GPL-3.0-only
"""Apply the VentryGram identity after the existing account-aware settings hook."""
from features120 import once
from ventry_build import VERSION


def settings(source):
    # VERSION comes from VentryRelease.java, also used to stamp the owner APK.
    # Only replace the visible label. Preserve Telegram's diagnostics and click handler.
    # Both the streamer-mode early return and the standard account path set this footer.
    for indent in (' ' * 12, ' ' * 8):
        source = once(source, '\n' + indent + 'versionView.setText(getVersionName());',
                      '\n' + indent + f'versionView.setText("VentryGram {VERSION}");')
    row = '''        items.add(SettingCell.Factory.of(19001, 0xff598bff, 0xff324dd6, R.drawable.ventry_glyph,
            "VentryGram", LocaleController.getInstance().getCurrentLocale().getLanguage().equals("ru") ? "Приватность, оформление и инструменты" : "Privacy, appearance and tools"));'''
    # Style the text on this item only. SettingCell is shared with unrelated recycled rows.
    source = once(source, row, '''        final int ventryAccent = org.telegram.ventrygram.VentryStyle.accent(currentAccount);
        final android.text.SpannableString ventryTitle = new android.text.SpannableString("VentryGram");
        ventryTitle.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD),
                0, ventryTitle.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        items.add(SettingCell.Factory.of(19001,
                androidx.core.graphics.ColorUtils.blendARGB(ventryAccent, 0xffffffff, 0.22f),
                ventryAccent, R.drawable.ventry_glyph, ventryTitle,
                "ru".equals(LocaleController.getInstance().getCurrentLocale().getLanguage())
                        ? "Невидимка и оформление" : "Ghost mode and appearance"));
        items.add(UItem.asShadow(null));''')
    long_click = '    private boolean onLongClick(UItem item, View view, int position, float x, float y) {'
    return once(source, long_click, '''    private void openVentrySection(long owner, String section) {
        if (isPaused() || getParentActivity() == null || currentAccount != UserConfig.selectedAccount
                || owner <= 0 || getUserConfig().getClientUserId() != owner) return;
        presentSettingFragment(org.telegram.ventrygram.VentrySettingsActivity.forSection(
                currentAccount, owner, this::setInfo, section));
    }

''' + long_click + '''
        if (item.id == 19001 && item.iconResId == R.drawable.ventry_glyph) {
            final long owner = getUserConfig().getClientUserId();
            final boolean ru = "ru".equals(LocaleController.getInstance().getCurrentLocale().getLanguage());
            ItemOptions.makeOptions(this, view)
                    .add(R.drawable.msg_customize, ru ? "Оформление" : "Appearance", () -> openVentrySection(owner, "DESIGN"))
                    .add(R.drawable.msg_retry, ru ? "Обновления" : "Updates", () -> openVentrySection(owner, "UPDATES"))
                    .setScrimViewBackground(listView.getClipBackground(view))
                    .show();
            return true;
        }''')
