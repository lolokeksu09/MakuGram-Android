# SPDX-License-Identifier: GPL-3.0-only
"""Load the account's visual preferences before the first frame of each main screen."""
from features120 import JAVA, once
import ventry_native_profile
import ventry_native_settings

def apply(root):
    for screen, patch in (('DialogsActivity', None), ('SettingsActivity', ventry_native_settings.settings),
                          ('ProfileActivity', ventry_native_profile.profile)):
        file = root / JAVA / 'ui' / (screen + '.java')
        source = file.read_text(encoding='utf-8')
        if patch:
            source = patch(source)
        anchor = '    public boolean onFragmentCreate() {'
        source = once(source, anchor, anchor + '\n        org.telegram.ventrygram.VentryStyle.activate(currentAccount);')
        file.write_text(source, encoding='utf-8')
