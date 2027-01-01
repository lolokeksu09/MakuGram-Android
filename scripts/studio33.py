# SPDX-License-Identifier: GPL-3.0-only
"""Route the main navigation to Telegram's own liquid, frosted or static background."""
from features120 import once


def glass(source):
    init = '''        BlurredBackgroundDrawableViewFactory iBlur3FactoryGlass = new BlurredBackgroundDrawableViewFactory(
            iBlur3SourceTabGlass != null ? iBlur3SourceTabGlass : iBlur3SourceColor,
            iBlur3SourceTabFrosted != null ? iBlur3SourceTabFrosted : iBlur3SourceColor,
            iBlur3SourceColor);
        iBlur3FactoryGlass.setSourceRootView(viewPositionWatcher, contentView);
        iBlur3FactoryGlass.setLiquidGlassEffectAllowed(true);

        tabsViewBackground = iBlur3FactoryGlass.create(tabsView, BlurredBackgroundProviderImpl.mainTabs(resourceProvider));
        tabsViewBackground.setRadius(dp(DialogsActivity.MAIN_TABS_HEIGHT / 2f));
        tabsViewBackground.setPadding(dp(DialogsActivity.MAIN_TABS_MARGIN - 0.334f));
        tabsView.setBackground(tabsViewBackground);'''
    source = once(source, init, '''        ventryWatcher = viewPositionWatcher;
        ventryBackgrounds = new BlurredBackgroundDrawable[3];
        ventryMode = -1;
        ventryRefreshTabs();''')
    mark = '    private BlurredBackgroundDrawable tabsViewBackground;'
    source = once(source, mark, mark + '''
    private ViewPositionWatcher ventryWatcher;
    private BlurredBackgroundDrawable[] ventryBackgrounds;
    private int ventryMode;

    // Create at most one drawable per mode / view tree. No per-frame settings or power queries.
    private void ventryRefreshTabs() {
        if (tabsView == null || ventryWatcher == null || contentView == null) return;
        int mode = org.telegram.ventrygram.VentryStyle.glassMode(currentAccount,
                org.telegram.ventrygram.VentryTools.lite(currentAccount));
        if (ventryMode == mode) return;
        ventryMode = mode;
        if (ventryBackgrounds[mode] == null) {
            org.telegram.utils.glass.source.GlassSource matte = mode == 2 || iBlur3SourceTabFrosted == null
                    ? iBlur3SourceColor : iBlur3SourceTabFrosted;
            BlurredBackgroundDrawableViewFactory factory = new BlurredBackgroundDrawableViewFactory(
                    mode == 0 && iBlur3SourceTabGlass != null ? iBlur3SourceTabGlass : matte, matte, iBlur3SourceColor);
            factory.setSourceRootView(ventryWatcher, contentView);
            factory.setLiquidGlassEffectAllowed(mode == 0);
            BlurredBackgroundDrawable fill = factory.create(tabsView, BlurredBackgroundProviderImpl.mainTabs(resourceProvider));
            fill.setRadius(dp(DialogsActivity.MAIN_TABS_HEIGHT / 2f));
            fill.setPadding(dp(DialogsActivity.MAIN_TABS_MARGIN - 0.334f));
            ventryBackgrounds[mode] = fill;
        }
        tabsViewBackground = ventryBackgrounds[mode];
        tabsView.setBackground(tabsViewBackground);
    }''')
    mark = '''        super.onResume();
        blur3_updateColors();'''
    source = once(source, mark, '''        super.onResume();
        ventryRefreshTabs();
        blur3_updateColors();''')
    source = once(source, 'if (!settings.isBlurEnabled) {', 'if (ventryMode == 2 || !settings.isBlurEnabled) {')
    source = once(source, 'return settings.isLiquidGlassEnabled && Build.VERSION.SDK_INT >= 33',
                  'return ventryMode == 0 && settings.isLiquidGlassEnabled && Build.VERSION.SDK_INT >= 33')
    return once(source, 'if (top >= view.getHeight()) {',
                'if (ventryMode == 2 || top >= view.getHeight()) {')
