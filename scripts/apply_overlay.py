#!/usr/bin/env python3
"""Fail-closed patch for Telegram Android revision 7606ec2c...; no network."""
import hashlib, pathlib, shutil, subprocess, sys
BASE = '7606ec2c479e52973bb7f6bee76ce30dfa925370'
ROOT = pathlib.Path(__file__).resolve().parents[1]
JAVA = pathlib.Path('TMessagesProj/src/main/java/org/telegram')
ROW = '        items.add(SettingCell.Factory.of(1, IconBackgroundColors.BLUE.top, IconBackgroundColors.BLUE.bottom, R.drawable.settings_account, getString(R.string.SettingsAccount), getString(R.string.SettingsAccountInfo)));'
SWITCH = '        switch (item.id) {\n            case 1:\n                presentSettingFragment(new UserInfoActivity());'
PHONE = '        if (user != null) {\n            sb.append(PhoneFormat.getInstance().format("+" + user.phone));\n        }\n        final String username = UserObject.getPublicUsername(user);'

def once(text, old, new):
    if text.count(old) != 1:
        raise ValueError('Expected exactly one source anchor: ' + old[:100])
    return text.replace(old, new, 1)

def patch_settings(text):
    if 'case 19001:' in text or 'SettingCell.Factory.of(19001,' in text:
        raise ValueError('MakuGram row ID already in use')
    text = once(text, ROW, '        items.add(SettingCell.Factory.of(19001, IconBackgroundColors.GREEN.top, IconBackgroundColors.GREEN.bottom, R.drawable.settings_features,\n            "MakuGram", LocaleController.getInstance().getCurrentLocale().getLanguage().equals("ru") ? "Функции MakuGram" : "MakuGram Features"));\n' + ROW)
    text = once(text, SWITCH, '        switch (item.id) {\n            case 19001:\n                org.telegram.makugram.MakuSettings.show(getParentActivity(), getUserConfig().getClientUserId(),\n                    LocaleController.getInstance().getCurrentLocale().getLanguage().equals("ru"), this::setInfo);\n                break;\n            case 1:\n                presentSettingFragment(new UserInfoActivity());')
    text = once(text, PHONE, '        if (user != null && !org.telegram.makugram.MakuSettings.hidePhoneInSettings(ApplicationLoader.applicationContext, user.id)) {\n            sb.append(PhoneFormat.getInstance().format("+" + user.phone));\n        }\n        final String username = UserObject.getPublicUsername(user);')
    return once(text, '            sb.append(" • @").append(username);', '            if (sb.length() > 0) sb.append(" • ");\n            sb.append("@").append(username);')

def main():
    if len(sys.argv) != 2: raise SystemExit('Usage: apply_overlay.py CHECKOUT')
    checkout = pathlib.Path(sys.argv[1]).resolve()
    head = subprocess.check_output(['git', '-C', str(checkout), 'rev-parse', 'HEAD'], text=True).strip()
    if head != BASE: raise SystemExit('Unsupported upstream revision: ' + head)
    path = checkout / JAVA / 'ui/SettingsActivity.java'
    dest = checkout / JAVA / 'makugram'
    if dest.exists(): raise SystemExit('Overlay already exists; use a new clean checkout')
    raw = path.read_bytes()
    blob = hashlib.sha1(f'blob {len(raw)}\0'.encode('ascii') + raw).hexdigest()
    if blob != '58639adf6146a6918c05a362f6baeb18bd579944':
        raise SystemExit('SettingsActivity.java differs from inspected upstream blob; refusing patch')
    source = raw.decode('utf-8')
    patched = patch_settings(source)
    shutil.copytree(ROOT / 'src/org/telegram/makugram', dest)
    path.write_text(patched, encoding='utf-8')
    print('Applied MakuGram settings row, account-scoped settings and settings header phone hiding')

if __name__ == '__main__': main()
