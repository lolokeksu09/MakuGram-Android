// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.ventrygram;

import android.app.*;
import android.content.*;
import android.os.Build;
import androidx.core.app.NotificationCompat;
import org.telegram.messenger.*;
import org.telegram.tlgen.*;

public final class Port120 {
    private static Context app(){return ApplicationLoader.applicationContext;}
    static String tr(String ru,String en) {
        return "ru".equals(LocaleController.getInstance().getCurrentLocale().getLanguage())?ru:en;
    }
    static long owner(int a){
        return UserConfig.isValidAccount(a)?UserConfig.getInstance(a).getClientUserId():0;
    }
    public static boolean flag(int a,String key,boolean fallback) {
        long user=owner(a);
        if(user<=0 || app()==null)return false;
        try {return VentrySettings.prefs(app(),user).getBoolean(key,fallback);}
        catch(ClassCastException bad){return false;}
    }
    public static boolean ghost(int a,String key) {return flag(a,"ghostMode",false)||flag(a,key,false);}
    // UI thread only. An on/off cycle must invalidate work queued before it, even
    // when the final mask happens to match. Never share that state across accounts.
    private static final int[] activityGenerations = new int[UserConfig.MAX_ACCOUNT_COUNT];
    private static final int[] readGenerations = new int[UserConfig.MAX_ACCOUNT_COUNT];
    public static int activityGeneration(int account) { return activityGenerations[account]; }
    public static int readGeneration(int account) { return readGenerations[account]; }
    static void applyGhost(int account,long user,SharedPreferences prefs,int mask) {
        if (user<=0 || owner(account)!=user || UserConfig.selectedAccount!=account) return;
        int before=DesktopOptions.mask(prefs);
        DesktopOptions.setMask(prefs,mask);
        ghostChanged(account,user,before,mask);
    }
    static void ghostChanged(int account,long user,int before,int mask) {
        int changed = before ^ mask;
        if ((changed & DesktopOptions.HIDE_ACTIVITY) != 0) activityGenerations[account]++;
        if ((changed & 2) != 0) readGenerations[account]++;
        if ((changed & 1) != 0) MessagesController.getInstance(account).makuPresenceChanged(user);
    }
    public static void makuAfterSend(int account,long captured) {
        if (!DesktopOptions.canSignal(captured,owner(account),ghost(account,"ghostHideOnline"))) return;
        TLMethod_account_updateStatus request = new TLMethod_account_updateStatus();
        request.offline=true;
        org.telegram.tgnet.ConnectionsManager.getInstance(account).sendRequest(request,
                (response,error)->{});
    }
    public static String registration(int a,long user){
        if(user<=0 || !flag(a,"estimateRegistration",false) || VentrySettings.streamerForAccount(app(),a)) return "";
        TLGen_User u=MessagesController.getInstance(a).getUser(user);
        if(u==null || u.bot || u.deleted) return "";
        return tr(" · оценка ≈ "," · estimate ≈ ")+PortPolicy.year(user);
    }
    public static long privateAuthor(int a,MessageObject msg){
        if(!flag(a,"replyPrivatelyEnabled",false)||msg==null||msg.currentAccount!=a||msg.messageOwner==null||
                msg.isOut()||msg.getDialogId()>=0||msg.getId()<=0||msg.isSponsored()||msg.isEphemeral()||
                msg.messageOwner.noforwards||!msg.canForwardMessage()||VentrySettings.streamerForAccount(app(),a)
                || VentrySettings.shouldConcealMessage(app(),a,msg)||VentrySettings.isFullyHiddenIncomingMessage(app(),a,msg)) return 0;
        long uid=msg.getFromChatId();
        MessagesController mc=MessagesController.getInstance(a);
        if(uid<=0||uid==owner(a)||uid==777000L||mc.isPeerNoForwards(msg.getDialogId())||
                mc.getSendPaidMessagesStars(uid)>0||mc.blockePeers.indexOfKey(uid)>=0||VentryDialogs.isSecret(a,uid))return 0;
        TLGen_User user=mc.getUser(uid);
        return user!=null && !user.deleted && !user.bot && !VentrySettings.isMaskedUser(app(),a,user)
                && !VentrySettings.isFullyHiddenUser(app(),a,user)?uid:0;
    }
    private static SharedPreferences notices(){return app().getSharedPreferences("maku_notification_timer",Context.MODE_PRIVATE);}
    public static boolean muted(){
        try { return PortPolicy.muted(notices().getLong("until",0),System.currentTimeMillis()); }
        catch (ClassCastException bad) { return false; }
    }
    private static final Runnable refreshNotices = () -> {
        if (!muted()) updateNotices(false);
    };
    private static void updateNotices(boolean silence) {
        for(int slot=0;slot<UserConfig.MAX_ACCOUNT_COUNT;slot++) {
            if(!UserConfig.isValidAccount(slot)) continue;
            NotificationsController ctl=NotificationsController.getInstance(slot);
            if(silence) ctl.hideNotifications();
            else ctl.showNotifications();
        }
    }
    static void mute(boolean enabled){
        notices().edit().putLong("until",enabled?System.currentTimeMillis()+1800000L:0L).apply();
        AndroidUtilities.cancelRunOnUIThread(refreshNotices);
        updateNotices(enabled);
        if(enabled) AndroidUtilities.runOnUIThread(refreshNotices,1800000L);
    }
    private static boolean unlocked(Context c) {
        KeyguardManager keyguard=(KeyguardManager)c.getSystemService(Context.KEYGUARD_SERVICE);
        return keyguard!=null && !keyguard.isKeyguardLocked() && !AndroidUtilities.needShowPasscode()
                && !SharedConfig.isWaitingForPasscodeEnter && SharedConfig.passcodeHash.length()==0;
    }
    private static final String PREFIX="org.telegram.makugram.ACTION_";
    // A notification can outlive a change of identity, masking policy or account.
    // Re-check the sender as well as the dialog (they differ in groups) at click time.
    static boolean copyAllowed(Context c, int a, long did, long author) {
        long user = owner(a);
        if (user <= 0 || did == 0 || author == 0 || did == 777000 || did == UserObject.VERIFY || did == UserObject.OAUTH
                || author == 777000 || author == UserObject.VERIFY || author == UserObject.OAUTH) return false;
        try {
            if (VentrySettings.maskAccount(c, UserConfig.selectedAccount, a)) return false;
            for (HiddenUsers.Mode mode : HiddenUsers.Mode.values()) {
                if (!VentrySettings.hiddenUsersEnabled(c, user, mode)) continue;
                HiddenUsers list = VentrySettings.hiddenUsers(c, user, mode);
                if (VentrySettings.matchesHiddenPeer(list, a, user, did)
                        || VentrySettings.matchesHiddenPeer(list, a, user, author)) return false;
                if (list.containsUsernames() && ((author > 0 && MessagesController.getInstance(a).getUser(author) == null)
                        || (did > 0 && MessagesController.getInstance(a).getUser(did) == null))) return false;
            }
            return owner(a) == user;
        } catch (RuntimeException invalid) { return false; }
    }

    private static PendingIntent action(int a,int id,String type,String value,long did,long author){
        Intent i=new Intent(app(),NotificationDismissReceiver.class).setAction(PREFIX+type+"."+a);
        i.putExtra("currentAccount",a).putExtra("owner",owner(a)).putExtra("did",did);
        if(value!=null)i.putExtra("copy",value).putExtra("sender",author);
        return PendingIntent.getBroadcast(app(),id,i,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
    }
    public static int actions(NotificationCompat.Builder builder,int a,int id,MessageObject msg,boolean preview,CharSequence rendered){
        if(msg==null || msg.messageOwner==null || msg.currentAccount!=a || msg.isStoryPush || msg.isStoryReactionPush
                || DialogObject.isEncryptedDialog(msg.getDialogId())||VentrySettings.streamerForAccount(app(),a))return 0;
        int n=0;
        long did=msg.getDialogId();
        if(flag(a,"muteButton",false)){
            builder.addAction(android.R.drawable.ic_lock_silent_mode,tr("Тишина 30 мин","Mute 30 min"),action(a,id,"MUTE",null,did,0));n++;
        }
        if(flag(a,"copyButton",false) && preview && rendered!=null && rendered.length()>0 && rendered.length()<=4096
                && copyAllowed(app(),a,did,msg.getFromChatId()) && !msg.messageOwner.noforwards
                && !msg.isEphemeral() && !msg.isSecretMedia() && !msg.isHiddenSensitive() && !msg.needDrawBluredPreview()
                && !MessagesController.getInstance(a).isPeerNoForwards(did) && unlocked(app())
                && !VentrySettings.shouldConcealMessage(app(),a,msg) && !VentrySettings.isFullyHiddenIncomingMessage(app(),a,msg)){
            builder.addAction(android.R.drawable.ic_menu_save,tr("Копировать","Copy"),action(a,id,"COPY",rendered.toString(),did,msg.getFromChatId()));n++;
        }
        return n;
    }
    public static boolean handle(Context c,Intent i,int a) {
        String op=i.getAction();
        if(op==null || !op.startsWith(PREFIX))return false;
        if(owner(a)<=0 || owner(a)!=i.getLongExtra("owner",0))return true;
        if(op.equals(PREFIX+"MUTE."+a) && flag(a,"muteButton",false)){
            mute(true);
            android.widget.Toast.makeText(c,tr("Уведомления чатов отключены на 30 минут","Chat notifications muted for 30 minutes"),android.widget.Toast.LENGTH_SHORT).show();
        }else if(op.equals(PREFIX+"COPY."+a) && unlocked(c) && flag(a,"copyButton",false) && !VentrySettings.streamerForAccount(c,a)){
            String text=i.getStringExtra("copy");
            long did=i.getLongExtra("did",0);
            if(text!=null && text.length()>0 && text.length()<=4096 && copyAllowed(c,a,did,i.getLongExtra("sender",0)) && !VentryDialogs.isSecret(a,did) &&
                    !MessagesController.getInstance(a).isPeerNoForwards(did)) AndroidUtilities.addToClipboard(text);
        }
        return true;
    }
}
