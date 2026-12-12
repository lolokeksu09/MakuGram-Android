#!/usr/bin/env python3
"""Personal testing only. Keep the upstream sample API, disable Firebase setup."""
import pathlib
import re
import subprocess
import sys
from apply_overlay import once
from google_repo_first import prioritize_google

PIN = "7606ec2c479e52973bb7f6bee76ce30dfa925370"
if len(sys.argv) not in (2, 3) or (len(sys.argv) == 3 and sys.argv[2] not in ("arm64-v8a", "x86_64")):
    raise SystemExit("Usage: configure_test_build.py CHECKOUT [arm64-v8a|x86_64]")
abi = sys.argv[2] if len(sys.argv) == 3 else "arm64-v8a"
root = pathlib.Path(sys.argv[1]).resolve()
if subprocess.check_output(["git", "-C", str(root), "rev-parse", "HEAD"], text=True).strip() != PIN:
    raise SystemExit("Unexpected upstream revision")
pending = {}

def edit(path, old, new):
    p = root / path
    pending[p] = once(pending.get(p, p.read_text(encoding="utf-8")), old, new)

# AndroidX artifacts are hosted by Google Maven. Avoid querying Central for them.
# Keep the upstream repository set and dependency versions unchanged.
for path, indent in [
    ("build.gradle", "        "),
    ("TMessagesProj/build.gradle", "    "),
    ("TMessagesProj_AppStandalone/build.gradle", "    "),
]:
    p = root / path
    pending[p] = prioritize_google(p.read_text(encoding="utf-8"), indent)

edit("gradle.properties", "APP_PACKAGE=org.telegram.messenger", "APP_PACKAGE=dev.ventry.makugram")
vars_path = "TMessagesProj/src/main/java/org/telegram/messenger/BuildVars.java"
for field, old, new in [
    ("CHECK_UPDATES", "true", "false"),
    ("SUPPORTS_PASSKEYS", "true", "false"),
    ("SUPPORTS_FPNV", "true", "false"),
    ("IS_BILLING_UNAVAILABLE", "false", "true"),
]:
    edit(vars_path, f"public static boolean {field} = {old};", f"public static boolean {field} = {new};")
# The public upstream sample API ID/hash are intentionally left unchanged.
# Do not configure or reuse a Firebase project owned by someone else.
for gradle in ["TMessagesProj/build.gradle", "TMessagesProj_AppStandalone/build.gradle"]:
    edit(gradle, "apply plugin: 'com.google.gms.google-services'", "// No Google Services processing in the private test build.")
edit("TMessagesProj_AppStandalone/build.gradle",
     'abiFilters "armeabi-v7a", "arm64-v8a", "x86", "x86_64"',
     f'abiFilters "{abi}"')
# The library owns the externalNativeBuild tasks; the app's filters alone
# affect packaging, but do not prevent the library from compiling all ABIs.
edit("TMessagesProj/build.gradle",
     "    defaultConfig {\n        minSdk 23",
     '    defaultConfig {\n        minSdk 23\n        ndk { abiFilters "' + abi + '" }')
# Use content-addressed compiler results, not cached APKs or CMake build trees.
for gradle in ["TMessagesProj/build.gradle", "TMessagesProj_AppStandalone/build.gradle"]:
    edit(gradle,
         "arguments '-DANDROID_STL=c++_static', '-DANDROID_PLATFORM=android-23'",
         "arguments '-DANDROID_STL=c++_static', '-DANDROID_PLATFORM=android-23', '-DCMAKE_C_COMPILER_LAUNCHER=/usr/bin/ccache', '-DCMAKE_CXX_COMPILER_LAUNCHER=/usr/bin/ccache'")
push = "TMessagesProj/src/main/java/org/telegram/messenger/PushListenerController.java"
edit(push, """        public boolean hasServices() {
            if (hasServices == null) {""", """        public boolean hasServices() {
            // No Firebase configuration or token registration in this test build.
            if (true) return false;
            if (hasServices == null) {""")
edit(push, """        public void onRequestPushToken() {
            String currentPushString = SharedConfig.pushString;""", """        public void onRequestPushToken() {
            if (true) return;
            String currentPushString = SharedConfig.pushString;""")
manifest = "TMessagesProj/config/release/AndroidManifest_standalone.xml"
edit(manifest, """        <service
            android:name="org.telegram.messenger.GcmPushListenerService" android:exported="true">""", """        <service
            android:name="org.telegram.messenger.GcmPushListenerService" android:enabled="false" android:exported="false">""")
edit(manifest, '        <meta-data android:name="firebase_analytics_collection_deactivated" android:value="true" />', '''        <provider android:name="com.google.firebase.provider.FirebaseInitProvider" tools:node="remove" />
        <meta-data android:name="firebase_messaging_auto_init_enabled" android:value="false" />
        <meta-data android:name="firebase_analytics_collection_deactivated" android:value="true" />''')
# Disable the inherited standalone Maps key for this unconfigured test.
p = root / manifest
s = pending[p]
s, n = re.subn(r'(<meta-data android:name="com.google.android.maps.v2.API_KEY" android:value=")[^"]+(" */>)', r'\g<1>\g<2>', s)
if n != 1:
    raise SystemExit("Unexpected standalone Maps configuration")
pending[p] = s
# Disable inherited optional Google sign-in and SafetyNet configuration.
p = root / vars_path
s = pending[p]
for field in ("SAFETYNET_KEY", "GOOGLE_AUTH_CLIENT_ID"):
    s, n = re.subn(r'(public static String ' + field + r' = ")[^"]+(";)', r'\g<1>\g<2>', s)
    if n != 1:
        raise SystemExit("Unexpected BuildVars configuration: " + field)
pending[p] = s
for path in (root / "TMessagesProj/src/main/res").glob("values*/strings.xml"):
    content = path.read_text(encoding="utf-8")
    changed = re.sub(r'(<string name="AppName">)[^<]*(</string>)', r'\g<1>MakuGram Test\g<2>', content)
    if changed != content:
        pending[path] = changed
for path, content in pending.items():
    path.write_text(content, encoding="utf-8")
# The JSON fixtures must not be used by either application or library plugin.
for module in ("TMessagesProj", "TMessagesProj_AppStandalone"):
    path = root / module / "google-services.json"
    if path.exists():
        path.unlink()
print(f"Configured isolated {abi} test APK: separate package, sample API, no configured Firebase.")
