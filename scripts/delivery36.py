# SPDX-License-Identifier: GPL-3.0-only
"""Final, pinned Android integrations for the independent client."""
import re
import subprocess
from features120 import JAVA, once

def revision(root):
    # Source downloads do not always have Git metadata. Never use an unrelated parent checkout.
    if not (root / '.git').exists():
        return 'port/026-forward-without-author'
    value = subprocess.check_output(['git', '-C', str(root), 'rev-parse', '--verify', 'HEAD'], text=True).strip()
    if not re.fullmatch('[a-f0-9]{40}', value):
        raise ValueError('Missing source revision')
    return value

def reminder(s):
    anchor = 'String accountUserID = data.getQueryParameter("account_user_id");'
    return once(s, anchor, anchor + '''
                                        if (data.getQueryParameterNames().contains("ventry_ref")) {
                                            long[] target = org.telegram.ventrygram.VentryReminder.resolve(this, intentAccount[0], data);
                                            if (target == null) {
                                                intent.setAction(null);
                                                return true;
                                            }
                                            userID = target[0] > 0 ? Long.toString(target[0]) : null;
                                            chatID = target[0] < 0 ? Long.toString(-target[0]) : null;
                                            msgID = Long.toString(target[1]);
                                            accountUserID = null;
                                        }''')

def connection(s):
    start = s.index('    public boolean isPushConnectionEnabled() {')
    end = s.index('\n    }',start)
    body = s[start:end]
    if body.count('getGlobalNotificationsSettings()') != 1 or body.count('getMainSettings(UserConfig.selectedAccount)') != 1:
        raise ValueError('Unexpected push connection policy')
    return once(s, body, '''    public boolean isPushConnectionEnabled() {
        return org.telegram.ventrygram.VentryDelivery.enabled(currentAccount);''')

def settings(s):
    old = 'preferences.getBoolean("pushConnection", getMessagesController().config.backgroundConnection.get())'
    if s.count(old) != 2:
        raise ValueError('Unexpected connection settings readers')
    return s.replace(old, 'org.telegram.ventrygram.VentryDelivery.enabled(currentAccount)')

def plan(root, checkout, updates, additions):
    patches = {
        'ui/LaunchActivity.java': reminder,
        'tgnet/ConnectionsManager.java': connection,
        'ui/NotificationsSettingsActivity.java': settings,
        'messenger/ApplicationLoader.java': lambda s: once(s, 'return new GoogleMapsProvider();',
            'return new org.telegram.ventrygram.VentryMapProvider();'),
        'ui/LocationActivity.java': lambda s: once(s, 'mapTypeButton.setContentDescription(getString(R.string.AccDescrMoreOptions));',
            'mapTypeButton.setVisibility(android.view.View.GONE); // Single built-in map style'),
        'ui/Components/ChatAttachAlertLocationLayout.java': lambda s: once(s, 'mapTypeButton.setClickable(true);',
            'mapTypeButton.setVisibility(android.view.View.GONE); // Single built-in map style'),
        'ventrygram/VentrySource.java': lambda s: once(s, '"port/026-forward-without-author"', '"'+revision(root)+'"')
    }
    def convert(item):
        path, data = item
        name = path.relative_to(checkout/JAVA).as_posix() if path.is_relative_to(checkout/JAVA) else ''
        if name in patches:
            data = patches.pop(name)(data.decode('utf-8')).encode('utf-8')
        return path, data
    result = ([convert(i) for i in updates],[convert(i) for i in additions])
    if patches:
        raise ValueError('Missing pinned surfaces: ' + str(sorted(patches)))
    return result
