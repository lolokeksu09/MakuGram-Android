# SPDX-License-Identifier: GPL-3.0-only
"""Extend the existing, audited private-peer projection and fragment gates in staging."""
from pathlib import Path

PACKAGE = Path('TMessagesProj/src/main/java/org/telegram/ventrygram')


def once(text, anchor, replacement):
    if text.count(anchor) != 1:
        raise ValueError(f'Vault expected one occurrence of {anchor[:85]}')
    return text.replace(anchor, replacement)


def dialogs(text):
    if 'VentryVault.' in text:
        raise ValueError('Vault already applied')
    # PIN folder settings and Vault are independent. Never write the union into either store.
    previous = 'return p == null || !foldersEnabled(p) ? Collections.emptySet() : p.getStringSet(SECRET, Collections.emptySet());'
    text = once(text, previous, '''Set<String> folders = p == null || !foldersEnabled(p)
                ? Collections.emptySet() : p.getStringSet(SECRET, Collections.emptySet());
        return VentryVaultPolicy.combine(folders, VentryVault.ids(p));''')
    text = once(text, 'return did != 0 && secretIds(account).contains(Long.toString(did));',
                '''if (did == 0) return false;
        SharedPreferences p = settings(account);
        return p != null && (VentryVault.contains(p, did) ||
                foldersEnabled(p) && p.getStringSet(SECRET, Collections.emptySet()).contains(Long.toString(did)));''')
    anchor = '    public static void lockFolders() {\n        grants.clear();'
    text = once(text, anchor, anchor + '\n        VentryVault.lock();')
    anchor = '    public static void switched(int previous, int next) {\n        lockFolders();'
    text = once(text, anchor, anchor + '\n        VentryVault.cancelChallenge();')
    anchor = '    public static boolean canStay(BaseFragment page, int account, long did) {'
    text = once(text, anchor, anchor + '''
        SharedPreferences vaultPrefs = settings(account);
        if (VentryVault.contains(vaultPrefs, did))
            return VentryVault.canStay(page, account, did, vaultPrefs);''')
    anchor = '    public static boolean allowOpen(BaseFragment page, int account, long did) {\n        if (canStay(page, account, did)) return true;'
    return once(text, anchor, anchor + '''
        if (VentryVault.contains(settings(account), did)) {
            VentryVault.denied();
            return false;
        }''')


def settings(text):
    if 'VentryVault.pause(this)' in text:
        raise ValueError('Vault lifecycle already applied')
    anchor = '        if (org.telegram.ventrygram.VentryBackup.result(this,requestCode,resultCode,data)) return;'
    text = once(text, anchor, '        if (VentryVault.result(this, requestCode, resultCode)) return;\n' + anchor)
    text = once(text, '|| page == Page.VAULT) refreshV3();',
                '|| (page == Page.VAULT && !VentryVault.awaiting(this))) refreshV3();\n        VentryVault.resume(this);')
    for method, callback in [('onPause', 'pause'), ('clearViews', 'destroy'), ('onFragmentDestroy', 'destroy')]:
        anchor = '    @Override public void ' + method + '() {'
        text = once(text, anchor, anchor + '\n        VentryVault.' + callback + '(this);')
    return text


def launch(text):
    if 'ventryPauseGuard' in text:
        raise ValueError('Vault recents already applied')
    field = '    private FlagSecureReason flagSecureReason;'
    text = once(text, field, field + '\n    private boolean ventryPauseGuard;')
    reason = 'flagSecureReason = new FlagSecureReason(getWindow(), () -> '
    text = once(text, reason, reason + 'ventryPauseGuard || ')
    for event, pausing in [('Pause', 'true'), ('Resume', 'false')]:
        anchor = '    protected void on' + event + '() {\n        super.on' + event + '();'
        text = once(text, anchor, anchor + '''
        ventryPauseGuard = org.telegram.ventrygram.VentryVault.recents(this, UserConfig.selectedAccount, ''' + pausing + ''');
        if (flagSecureReason != null) flagSecureReason.invalidate();''')
    account = '        UserConfig.selectedAccount = account;\n        UserConfig.getInstance(0).saveConfig(false);'
    return once(text, account, account + '''
        org.telegram.ventrygram.VentryVault.recents(this, account, false);''')


def chat(text):
    anchor = '    public void onFragmentDestroy() {'
    return once(text, anchor, anchor + '\n        org.telegram.ventrygram.VentryVault.release(this);')


def apply(root):
    paths = [(root / PACKAGE / 'VentryDialogs.java', dialogs), (root / PACKAGE / 'VentrySettingsActivity.java', settings)]
    ui = root / PACKAGE.parent / 'ui'
    if ui.is_dir():
        paths.extend([(ui / 'LaunchActivity.java', launch), (ui / 'ChatActivity.java', chat)])
    changes = {path: patch(path.read_text(encoding='utf-8')) for path, patch in paths}
    for path, text in changes.items():
        path.write_text(text, encoding='utf-8')
