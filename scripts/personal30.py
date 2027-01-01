# SPDX-License-Identifier: GPL-3.0-only
"""Focus uses Telegram's ordinary silent delivery path. Never lift an existing mute."""
from features120 import JAVA, once


def notifications(source):
    anchor = '            if (!notifyAboutLast || !value || MediaController.getInstance().isCapturingAudio() || silent == 1) {'
    if 'VentryFocus.silence(' in source:
        raise ValueError('Focus already installed')
    return once(source, anchor, '''            if (notifyAboutLast && !story && !lastMessageObject.isOauthPush && !lastMessageObject.isStoryReactionPush
                    && !lastMessageObject.isReactionPush && org.telegram.ventrygram.VentryFocus.silence(
                    currentAccount, dialog_id, DialogObject.isUserDialog(dialog_id), lastMessageObject.messageOwner.mentioned)) {
                notifyAboutLast = false;
            }
''' + anchor)


def launch(source):
    # This is inside onPause, after statistics flush. Save only allowlisted UI settings.
    anchor = '        org.telegram.ventrygram.VentryInsights.pause();'
    if 'VentryBackup.checkpoint(' in source:
        raise ValueError('Automatic backup already installed')
    return once(source, anchor, anchor + '''
        org.telegram.ventrygram.VentryBackup.checkpoint(UserConfig.selectedAccount);''')


def apply(root):
    paths = (('messenger/NotificationsController.java', notifications), ('ui/LaunchActivity.java', launch))
    changes = {root / JAVA / key: patch((root / JAVA / key).read_text(encoding='utf-8'))
               for key, patch in paths}
    for path, data in changes.items():
        path.write_text(data, encoding='utf-8')
