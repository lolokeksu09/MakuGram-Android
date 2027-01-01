"""Hint to Android about the visible scrolling surfaces after Telegram's normal resume."""
from features120 import JAVA, once

VIEWS = {
    'ChatActivity': 'org.telegram.ventrygram.VentryTools.rate(chatListView, currentAccount);',
    'ProfileActivity': 'org.telegram.ventrygram.VentryTools.rate(listView, currentAccount);',
    'DialogsActivity': ('if (viewPages != null) for (ViewPage ventryPage : viewPages) {\n'
                        '            if (ventryPage != null) org.telegram.ventrygram.VentryTools.rate(ventryPage.listView, currentAccount);\n'
                        '        }')
}


def patch(source, target):
    anchor = '    public void onResume() {\n        super.onResume();'
    activate = '\n        org.telegram.ventrygram.VentryStyle.activate(currentAccount);'
    if target == 'DialogsActivity' and anchor + activate in source:
        anchor += activate
    if 'org.telegram.ventrygram.VentryTools.rate(' in source:
        raise ValueError('Frame rate hook applied twice')
    return once(source, anchor, anchor + '\n        ' + VIEWS[target])


def power(source, target):
    tools = 'org.telegram.ventrygram.VentryTools.'
    if target == 'ChatActivity':
        watch = tools + 'watchScreen(this, chatMode == MODE_DEFAULT && !isInPreviewMode(), chatListView);'
    elif target == 'ProfileActivity':
        watch = tools + 'watchScreen(this, false, listView);'
    else:
        watch = """if (viewPages != null) {
            android.view.View[] ventryLists = new android.view.View[viewPages.length];
            for (int i = 0; i < viewPages.length; i++) {
                if (viewPages[i] != null) ventryLists[i] = viewPages[i].listView;
            }
            org.telegram.ventrygram.VentryTools.watchScreen(this, false, ventryLists);
        }"""
    source = once(source, VIEWS[target], VIEWS[target] + '\n        ' + watch)
    for callback in ('onPause', 'onFragmentDestroy'):
        anchor = '    public void ' + callback + '() {'
        source = once(source, anchor, anchor + '\n        ' + tools + 'stopWatching(this);')
    return source


def apply(root):
    changes = {}
    for target in VIEWS:
        path = root / JAVA / 'ui' / (target + '.java')
        changes[path] = power(patch(path.read_text(encoding='utf-8'), target), target)
    for path, source in changes.items():
        path.write_text(source, encoding='utf-8')
