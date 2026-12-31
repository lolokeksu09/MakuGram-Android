"""Place the feed in the main dialog list's overflow menu, outside selection and search."""
from features120 import JAVA, once

def apply(root):
    path = root / JAVA / 'ui/DialogsActivity.java'
    source = path.read_text(encoding="utf-8")
    mark = '        final boolean makuPanel = !makuShowAll && makuMainUnreadScope() && searchString == null;'
    path.write_text(once(source, mark, mark + '''
        if (makuPanel && org.telegram.makugram.VentryFeed.available(this)) {
            io.add(R.drawable.msg_discussion, org.telegram.makugram.MakuDialogs.tr("Лента каналов", "Channel feed"),
                    () -> AndroidUtilities.runOnUIThread(() -> org.telegram.makugram.VentryFeed.open(this, false), 180));
        }'''), encoding="utf-8")
