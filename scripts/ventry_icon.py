"""Install VentryGram artwork into Telegram Android 6121048f as one overlay."""
import hashlib
import subprocess
from pathlib import Path

RES = Path('TMessagesProj/src/main/res')
STANDALONE = Path('TMessagesProj_AppStandalone/src/main/res')
SELECTOR = Path('TMessagesProj/src/main/java/org/telegram/ui/LauncherIconController.java')
SPLASH = RES / 'drawable/tg_splash_320.xml'
BLOBS = {
    SELECTOR: '49bf821535d8219bc053b49470b9e749ddfbc6ad',
    SPLASH: 'e46e5f6f9999ab6a2a6aaa06262fa7f927413939',
    RES / 'mipmap-anydpi-v26/ic_launcher.xml': '5a996b470104c6adb98e56fce38b82aee63f5743',
    RES / 'mipmap-anydpi-v26/ic_launcher_round.xml': '527bf8f90b385c52bcbaffa494677946a999b31a',
    STANDALONE / 'mipmap-anydpi-v26/ic_launcher_sa.xml': 'd35267739aa374d75200adfa117ee8bef47e5f9c',
}

NS = 'xmlns:android="http://schemas.android.com/apk/res/android"'
ADAPTIVE = f"""<adaptive-icon {NS}>
    <background android:drawable="@drawable/ventry_background" />
    <foreground android:drawable="@drawable/ventry_foreground" />
    <monochrome android:drawable="@drawable/ventry_monochrome" />
</adaptive-icon>
"""
COBALT = '#2045DD'
SQUARE = 'M0 0 H108 V108 H0 Z'
TILE = 'M31 4 H77 Q104 4 104 31 V77 Q104 104 77 104 H31 Q4 104 4 77 V31 Q4 4 31 4 Z'
DISC = 'M54 4 A50 50 0 1 1 54 104 A50 50 0 1 1 54 4 Z'
SPLASH_DISC = 'M54 22 A32 32 0 1 1 54 86 A32 32 0 1 1 54 22 Z'
# A single 108dp master. Both wings fit inside the adaptive icon's 66dp safe circle.
WINGS = (
    ('#79D9FF', 'M29 40 Q27 40 28 42 L48 74 Q50 77 54 77 L60 65 L46 44 Q43 40 37 40 Z'),
    ('#469CFF', 'M46 44 L60 65 L54 77 Q50 77 48 74 L43 66 Q52 54 46 44 Z'),
    ('#FFFFFF', 'M47 72.4 Q50 74 51.5 68 L62.5 42 Q66.5 34 74.5 34 H78 Q80 34 79 36 L60 73 Q58 77 54 77 Q50 77 47 72.4 Z'),
)


def vector(size, scale=1, background=None, mono=False):
    lines = [f'<vector {NS} android:width="{size}dp" android:height="{size}dp"',
             '    android:viewportWidth="108" android:viewportHeight="108">']
    if background:
        lines.append(f'    <path android:fillColor="{COBALT}" android:pathData="{background}" />')
    if scale:
        lines.append(f'    <group android:pivotX="54" android:pivotY="54" android:scaleX="{scale}" android:scaleY="{scale}">')
        for color, data in WINGS:
            fill = '#FFFFFF' if mono else color
            lines.append(f'        <path android:fillColor="{fill}" android:pathData="{data}" />')
        lines.append('    </group>')
    return '\n'.join(lines + ['</vector>', '']).encode()


def blob_id(data):
    return hashlib.sha1(f'blob {len(data)}\0'.encode() + data).hexdigest()


def plan(root, updates, additions):
    """Participate in apply_overlay's preflight, collision checks and rollback."""
    updates, additions = list(updates), list(additions)
    for rel, expected in BLOBS.items():
        target = root / rel
        present = target.exists()
        raw = target.read_bytes() if present else subprocess.check_output(
            ['git', '-C', str(root), 'show', 'HEAD:' + rel.as_posix()])
        if blob_id(raw) != expected:
            raise ValueError(f'VentryGram icon upstream mismatch: {rel}')
        if rel == SELECTOR:
            # Other variants share Telegram's original foreground. Only the default changes.
            old = b'DEFAULT("DefaultIcon", R.drawable.icon_background_sa, R.mipmap.icon_foreground_sa,'
            if raw.count(old) != 1:
                raise ValueError('Missing default launcher icon anchor')
            data = raw.replace(old, b'DEFAULT("DefaultIcon", R.drawable.ventry_background, R.drawable.ventry_foreground,')
        elif rel == SPLASH:
            data = vector(288, 0.86, SPLASH_DISC)
        else:
            data = ADAPTIVE.encode()
            # anydpi takes priority over density PNGs on API 23–25, then v26 takes over.
            legacy = target.parent.parent / 'mipmap-anydpi-v23' / target.name
            shape = DISC if rel.stem == 'ic_launcher_round' else TILE
            additions.append((legacy, vector(48, 1.27, shape)))
        (updates if present else additions).append((target, data))

    drawables = {
        'background': vector(108, 0, SQUARE),
        'foreground': vector(108),
        'monochrome': vector(108, mono=True),
        'mark': vector(48, 1.27, TILE),
        'glyph': vector(24, 1.65, mono=True),
        **{name: (Path(__file__).resolve().parents[1] / 'resources/drawable' / f'ventry_{name}.xml').read_bytes()
           for name in ('feed', 'translate')},
    }
    additions.extend((root / RES / f'drawable/ventry_{name}.xml', data)
                     for name, data in drawables.items())
    return updates, additions


def apply(root):
    from apply_overlay import apply_write_plan
    apply_write_plan(*plan(Path(root), [], []))
