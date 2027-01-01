"""Configure the separate, non-debuggable owner APK without changing the protocol version."""
from pathlib import Path
import sys
import re

# Use the same version on the About page and in the standalone package.
_RELEASE = Path(__file__).resolve().parents[1] / "src/org/telegram/ventrygram/VentryRelease.java"
_PART = r'(?:0|[1-9][0-9]{0,8})'
VERSION, = re.findall(rf'(?m)^    static final String VERSION = "([1-9][0-9]{{0,8}}[.]{_PART}(?:[.]{_PART})?v)";$', _RELEASE.read_text())
APP = "dev.ventry.gram"
CERT = "359c0e70b962ae19bf8b0866c4aaf14ed9d791806a3e44f97d2d1d34e7b4488e"

def configure(root):
    changes = {}
    for module in ('TMessagesProj', 'TMessagesProj_AppStandalone'):
        path = root / module / 'build.gradle'
        text = path.read_text()
        start = text.index('        debug {', text.index('    buildTypes {'))
        end = text.index('\n        }',start)
        section = text[start:end]
        before = ['jniDebuggable true']
        if module == 'TMessagesProj':
            before += ['"DEBUG_VERSION", "true"', '"DEBUG_PRIVATE_VERSION", "true"']
        else:
            before.append('debuggable true')
            if text.count('versionName APP_VERSION_NAME') != 1:
                raise ValueError('Unexpected app version source')
            text = text.replace('versionName APP_VERSION_NAME', 'versionName "' + VERSION + '"')
        for field in before:
            if section.count(field) != 1:
                raise ValueError('Missing exact build flag ' + field)
            section = section.replace(field,field.replace('true','false'))
        changes[path] = text[:start] + section + text[end:]
    for path, content in changes.items():
        path.write_text(content)

if __name__ == '__main__':
    configure(Path(sys.argv[1]))
