"""Desktop 1.2 account state, news visibility and outgoing activity on the pinned Telegram build."""
from features120 import JAVA, once

SERIALIZE = '            NativeByteBuffer buffer = new NativeByteBuffer(object.getObjectSize());'
REPLY = '''                    Utilities.stageQueue.postRunnable(() -> {
                        if (onComplete != null) {
                            onComplete.run(finalResponse, finalError);'''
SEND = '            native_sendRequest(currentAccount, buffer.address, flags, datacenterId, connectionType, immediate, requestToken, downloadSize);'


def transport(s):
    # A preference might change between queuing a presence update and serializing it.
    s=once(s,SERIALIZE,'''            if (object instanceof org.telegram.tlgen.TLMethod_account_updateStatus
                    && org.telegram.ventrygram.Port120.ghost(currentAccount, "ghostHideOnline")) {
                ((org.telegram.tlgen.TLMethod_account_updateStatus)object).offline = true;
            }
            final boolean makuOutgoing = object instanceof TLRPC.TL_messages_sendMessage
                    || object instanceof TLRPC.TL_messages_sendMedia
                    || object instanceof TLMethod_messages_sendMultiMedia
                    || object instanceof TLMethod_messages_forwardMessages;
            final long makuSender = makuOutgoing && org.telegram.ventrygram.Port120.ghost(currentAccount,"ghostHideOnline")
                    ? getUserConfig().getClientUserId() : 0L;
''' + SERIALIZE)
    s=once(s,REPLY,REPLY.replace('                        if (onComplete != null)', '''                        if (makuSender > 0) org.telegram.ventrygram.Port120.makuAfterSend(currentAccount,makuSender);
                        if (onComplete != null)'''))
    return once(s,SEND,SEND+'''
            if (makuSender > 0) org.telegram.ventrygram.Port120.makuAfterSend(currentAccount,makuSender);''')


def controller(s):
    a='public boolean newsFeedAllowed() {'
    s=once(s,a,a+'''
        if (org.telegram.ventrygram.Port120.flag(currentAccount,"disableNewsFeed",false)) return false;''')
    a='    private int statusRequest;'
    s=once(s,a,'''    public void makuPresenceChanged(long owner) {
        Utilities.stageQueue.postRunnable(() -> {
            if (owner<=0 || owner!=getUserConfig().getClientUserId()) return;
            if (statusRequest!=0) getConnectionsManager().cancelRequest(statusRequest,true);
            statusRequest=0;
            statusSettingState=0;
            lastStatusUpdateTime=0;
            offlineSent=false;
            if (org.telegram.ventrygram.Port120.ghost(currentAccount,"ghostHideOnline"))
                org.telegram.ventrygram.Port120.makuAfterSend(currentAccount,owner);
        });
    }

''' + a)
    return once(s, 'org.telegram.ventrygram.Port120.flag(currentAccount,"increaseMessageSelectLimit",true)',
                'org.telegram.ventrygram.VentrySettings.increaseMessageSelectLimit(ApplicationLoader.applicationContext,getUserConfig().getClientUserId())')


def panel(s):
    a='        if (option(account, "ghostShortcut")) shortcut(list, "ghostMode", tr("Режим невидимки", "Ghost mode"));'
    s=once(s,a,'''        if (option(account, "ghostShortcut")) {
            try {
                int mask=DesktopOptions.mask(prefs);
                boolean on=mask==DesktopOptions.ALL;
                command(list,tr("Полная невидимка","Full ghost mode") + (on ? tr(" · вкл.", " · on") : tr(" · выкл.", " · off")), () -> {
                    if (valid() && mask==DesktopOptions.mask(prefs)) {
                        Port120.applyGhost(account,owner,prefs,on ? 0 : DesktopOptions.ALL);
                        refresh();
                        say(on ? tr("Полная невидимка выключена. Правила чатов сохранены.","Full Ghost off. Chat rules are unchanged.") : tr("Невидимка включена","Ghost mode on"));
                    }
                });
            } catch (ClassCastException bad) {
                say(tr("Проверьте настройки невидимки","Check ghost mode settings"));
            }
        }''')
    return s


def apply(root):
    for name,fn in [('messenger/MessagesController',controller),('tgnet/ConnectionsManager',transport),
                    ('ventrygram/VentryDialogs',panel)]:
        path=root/JAVA/(name+'.java')
        path.write_text(fn(path.read_text(encoding="utf-8")),encoding="utf-8")
