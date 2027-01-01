"""Limit dialog thumbnail work and keep optional warmup out of the first frame."""
from features120 import JAVA, once

TOOLS = 'org.telegram.ventrygram.VentryTools'

def dialogs(source):
    avatar = 'avatarImage.setForUserOrChat(user, avatarDrawable, null, true, VectorAvatarThumbDrawable.TYPE_SMALL, false);'
    source = once(source, avatar, avatar.replace('null, true,', 'null, !' + TOOLS + '.spareMedia(currentAccount),'))
    thumb = 'TLRPC.PhotoSize bigThumb = FileLoader.getClosestPhotoSizeWithSize(photoThumbs, AndroidUtilities.getPhotoSize(), false, null, true);'
    if source.count(thumb) != 2:
        raise ValueError('DialogCell photo/paid preview anchors changed')
    return source.replace(thumb, '''TLRPC.PhotoSize bigThumb = TOOLS.spareMedia(currentAccount) ? null :
                FileLoader.getClosestPhotoSizeWithSize(photoThumbs, Math.min(160, dp(36)), false, null, true);'''.replace('TOOLS', TOOLS))


def launch(source):
    mark = '    protected void onCreate(Bundle savedInstanceState) {'
    source = once(source, mark, mark + '\n        final long ventryStarted = android.os.SystemClock.uptimeMillis();')
    mark = '        setContentView(frameLayout);'
    source = once(source, mark, mark + '\n        ' + TOOLS + '.observeStart(frameLayout, ventryStarted);')
    selection = '        UserConfig.selectedAccount = account;\n        UserConfig.getInstance(0).saveConfig(false);'
    return once(source, selection, selection.replace('        UserConfig.getInstance', '        ' + TOOLS + '.switchedTo(account);\n        UserConfig.getInstance'))


def app(source):
    # This is optional pre-warming only. Never defer account, push or renderer setup.
    mark = '            org.telegram.utils.twidget.WidgetSandboxSession.prewarmEngine(applicationContext);'
    return once(source, mark, '''            if (TOOLS.canPrewarm(applicationContext, UserConfig.selectedAccount)) {
                org.telegram.utils.twidget.WidgetSandboxSession.prewarmEngine(applicationContext);
            }'''.replace('TOOLS', TOOLS))


def apply(root):
    for name, patch in [('ui/Cells/DialogCell', dialogs), ('ui/LaunchActivity', launch),
                        ('messenger/ApplicationLoader', app)]:
        path = root / JAVA / (name + '.java')
        path.write_text(patch(path.read_text(encoding='utf-8')), encoding='utf-8')
