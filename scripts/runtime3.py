"""Hint to Android about the visible scrolling surfaces after Telegram's normal resume."""
from features120 import JAVA, once

VIEWS = {
    'ChatActivity': 'org.telegram.makugram.VentryTools.rate(chatListView, currentAccount);',
    'ProfileActivity': 'org.telegram.makugram.VentryTools.rate(listView, currentAccount);',
    'DialogsActivity': ('if (viewPages != null) for (ViewPage ventryPage : viewPages) {\n'
                        '            if (ventryPage != null) org.telegram.makugram.VentryTools.rate(ventryPage.listView, currentAccount);\n'
                        '        }')
}


def patch(source, target):
    anchor = '    public void onResume() {\n        super.onResume();'
    activate = '\n        org.telegram.makugram.VentryStyle.activate(currentAccount);'
    if target == 'DialogsActivity' and anchor + activate in source:
        anchor += activate
    if 'org.telegram.makugram.VentryTools.rate(' in source:
        raise ValueError('Frame rate hook applied twice')
    return once(source, anchor, anchor + '\n        ' + VIEWS[target])


def apply(root):
    changes = {}
    for target in VIEWS:
        path = root / JAVA / 'ui' / (target + '.java')
        changes[path] = patch(path.read_text(encoding='utf-8'), target)
    for path, source in changes.items():
        path.write_text(source, encoding='utf-8')
