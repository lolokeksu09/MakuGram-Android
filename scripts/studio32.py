# SPDX-License-Identifier: GPL-3.0-only
"""Separate button order from Telegram's stable page indices and optional tab bindings."""
from features120 import once

STYLE = 'org.telegram.ventrygram.VentryStyle'
ICON = 'org.telegram.ventrygram.VentryTabIcon'
ACCOUNT = 'org.telegram.messenger.UserConfig.selectedAccount'


def bar(source):
    for index, name in enumerate(('CHATS', 'NEWS', 'CONTACTS', 'SETTINGS', 'CALLS', 'PROFILE')):
        if f'private static final int INDEX_{name} = {index};' not in source:
            raise ValueError('Main tab destination changed: ' + name)
    # Keep Telegram's native page, badge, accessibility and long-click bindings. AnimatedLinearLayout
    # derives holder order from child indices in onLayout. Removing a child would delete its holder.
    source = once(source, '        tabsView = new MainTabsLayout(context, resourceProvider);',
                  f'''        {STYLE}.activate(currentAccount);
        tabsView = new MainTabsLayout(context, resourceProvider);''')
    source = once(source, 'for (final int index : TABS_ORDER) {',
                  f'for (final int index : {STYLE}.mainTabs(currentAccount, TABS_ORDER)) {{')
    mark = '    public void onResume() {\n        super.onResume();'
    return once(source, mark, mark + f'''
        if (tabsView != null && tabs != null && tabsView.getChildCount() == TABS_ORDER.length) {{
            int[] order = {STYLE}.mainTabs(currentAccount, TABS_ORDER);
            for (int i = 0; i < order.length; i++) {{
                if (tabsView.getChildAt(i) != tabs[order[i]]) {{
                    for (int index : order) tabsView.bringChildToFront(tabs[index]);
                    tabsView.requestLayout();
                    break;
                }}
            }}
            for (GlassTabView tab : tabs) tab.invalidate();
        }}''')


def icons(source):
    mark = '    private boolean ventryMainTab;'
    source = once(source, mark, mark + f'''
    private {ICON} ventryIcon;

    @Override
    protected boolean drawChild(Canvas canvas, android.view.View child, long drawingTime) {{
        if (child != imageView || !ventryMainTab || tabAnimation == null || !{STYLE}.tabIcons({ACCOUNT})) {{
            return super.drawChild(canvas, child, drawingTime);
        }}
        if (ventryIcon == null) {{
            int kind;
            switch (tabAnimation) {{
                case CHATS: kind = {ICON}.CHATS; break;
                case NEWS: kind = {ICON}.NEWS; break;
                case CONTACTS: kind = {ICON}.CONTACTS; break;
                case SETTINGS: kind = {ICON}.SETTINGS; break;
                case CALLS: kind = {ICON}.CALLS; break;
                default: return super.drawChild(canvas, child, drawingTime);
            }}
            ventryIcon = new {ICON}(kind);
        }}
        float progress = hasGestureSelectedOverride ? gestureSelectedOverride : isSelectedAnimator.getFloatValue();
        ventryIcon.drawAt(canvas, child.getX(), child.getY(), child.getWidth(),
                ColorUtils.blendARGB(colorDefault, colorSelected, progress), progress);
        return false;
    }}''')
    # No second animation clock. Keep the original resting frame available when returning to Telegram icons.
    return once(source, '    private void checkPlayAnimation(boolean animated) {',
                f'''    private void checkPlayAnimation(boolean animated) {{
        if (ventryMainTab && {STYLE}.tabIcons({ACCOUNT})) animated = false;''')
