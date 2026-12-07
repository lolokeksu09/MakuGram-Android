#!/usr/bin/env python3
"""Configure an isolated *debug-only* build, never the official package or signer."""
import json, os, pathlib, re, sys
from apply_overlay import once
PACKAGE='dev.ventry.makugram'
if len(sys.argv) != 2: raise SystemExit('Usage: configure_build.py CHECKOUT')
root=pathlib.Path(sys.argv[1]).resolve()
api_id=os.environ.get('MAKU_API_ID','')
api_hash=os.environ.get('MAKU_API_HASH','')
if not re.fullmatch(r'[1-9][0-9]{0,9}', api_id) or int(api_id)>2147483647 or api_id=='4' or not re.fullmatch(r'[a-fA-F0-9]{32}',api_hash) or api_hash.lower()=='014b35b6184100b085b0d0572f9b5103':
    raise SystemExit('Supply your own Telegram API credentials (MAKU_API_ID, MAKU_API_HASH).')
try: firebase=json.loads(os.environ.get('MAKU_FIREBASE_JSON',''))
except ValueError: raise SystemExit('MAKU_FIREBASE_JSON must be a Firebase configuration JSON.')
packages={client.get('client_info',{}).get('android_client_info',{}).get('package_name') for client in firebase.get('client',[])}
if PACKAGE+'.web' not in packages: raise SystemExit('Firebase must include '+PACKAGE+'.web')
props=root/'gradle.properties'
p=once(props.read_text(encoding='utf-8'),'APP_PACKAGE=org.telegram.messenger','APP_PACKAGE='+PACKAGE)
# Default upstream password/alias are used ONLY with a freshly generated CI debug key.
vars=root/'TMessagesProj/src/main/java/org/telegram/messenger/BuildVars.java'
v=vars.read_text(encoding='utf-8')
for old,new in [('public static int APP_ID = 4;',f'public static int APP_ID = {api_id};'),('public static String APP_HASH = "014b35b6184100b085b0d0572f9b5103";',f'public static String APP_HASH = "{api_hash}";'),('public static boolean CHECK_UPDATES = true;','public static boolean CHECK_UPDATES = false;'),('public static boolean SUPPORTS_PASSKEYS = true;','public static boolean SUPPORTS_PASSKEYS = false;'),('public static boolean SUPPORTS_FPNV = true;','public static boolean SUPPORTS_FPNV = false;'),('public static boolean IS_BILLING_UNAVAILABLE = false;','public static boolean IS_BILLING_UNAVAILABLE = true;')]:
    v=once(v,old,new)
for path in (root/'TMessagesProj/src/main/res').glob('values*/strings.xml'):
    content=path.read_text(encoding='utf-8')
    changed=re.sub(r'(<string name="AppName">)[^<]*(</string>)',r'\g<1>MakuGram\g<2>',content)
    if changed!=content: path.write_text(changed,encoding='utf-8')
props.write_text(p,encoding='utf-8'); vars.write_text(v,encoding='utf-8')
(root/'TMessagesProj_AppStandalone/google-services.json').write_text(json.dumps(firebase),encoding='utf-8')
print('Configured isolated debug package dev.ventry.makugram.web; no credential values printed.')
