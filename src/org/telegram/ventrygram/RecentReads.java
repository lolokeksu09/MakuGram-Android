// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.ventrygram;

import android.app.AlertDialog;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Bundle;
import android.widget.*;
import android.view.View;
import android.view.ViewGroup;
import java.lang.ref.WeakReference;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;
import java.util.*;
import java.util.concurrent.*;
import org.telegram.messenger.*;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ChatActivity;

public final class RecentReads {
    static final int PREVIEW_LIMIT = 240;
    private static final ExecutorService worker = Executors.newSingleThreadExecutor();
    private static final ExecutorService previews = Executors.newSingleThreadExecutor();
    private static final Map<Long,Long> previousChannel = new ConcurrentHashMap<>();
    private static final Map<Long,Long> revisions = new ConcurrentHashMap<>();
    private static final Map<Long,WeakReference<AlertDialog>> open = new HashMap<>();
    private static long revision(long user) { return revisions.getOrDefault(user,0L); }
    private static long invalidate(long user) {
        long version = revisions.merge(user,1L,Long::sum);
        AndroidUtilities.runOnUIThread(() -> {
            if (version != revision(user)) return;
            WeakReference<AlertDialog> dialog = open.remove(user);
            AlertDialog current=dialog==null?null:dialog.get();
            if (current!=null) current.dismiss();
        });
        return version;
    }
    private static SQLiteDatabase db;
    private static SQLiteDatabase db() {
        if (db==null) {
            SQLiteDatabase conn=SQLiteDatabase.openOrCreateDatabase(new java.io.File(
                    ApplicationLoader.applicationContext.getNoBackupFilesDir(),"maku-reads.db"),null);
            conn.execSQL("CREATE TABLE IF NOT EXISTS reads (owner INTEGER, peer INTEGER, mid INTEGER, viewed INTEGER, preview TEXT, PRIMARY KEY(owner,peer,mid))");
            conn.execSQL("CREATE INDEX IF NOT EXISTS recent_by_owner ON reads(owner, viewed)");
            db=conn;
        }
        return db;
    }
    private static void prune(long owner) {
        // Read the latest setting on the serial database queue, even when recording is off.
        int hours=HiddenStore.prefs(ApplicationLoader.applicationContext,owner).getInt("recentReadPostsRetentionHours",168);
        db().execSQL("DELETE FROM reads WHERE owner=? AND (viewed<? OR rowid IN (SELECT rowid FROM reads WHERE owner=? ORDER BY viewed DESC,rowid DESC LIMIT -1 OFFSET 2000))",
                new Object[]{owner,System.currentTimeMillis()-PortPolicy.hours(hours)*3600000L,owner});
    }
    public static void enforceRetention(long owner) {
        if (owner<=0) return;
        worker.execute(()->{
            try { if (hasDatabase()) prune(owner); }
            catch (RuntimeException error) { FileLog.e(error); }
        });
    }
    private static final Map<String,Long> seen=Collections.synchronizedMap(new LinkedHashMap<>());
    private static boolean allowed(int a,long user,long did) {
        return a==UserConfig.selectedAccount && did<0 && user>0 && user==Port120.owner(a) && Port120.flag(a,"recentReadPostsEnabled",false)
                && !VentrySettings.streamerForAccount(ApplicationLoader.applicationContext,a) && !VentryDialogs.isSecret(a,did);
    }
    private static TLGen_Chat channel(int a,long user,long did) {
        if (!allowed(a,user,did)) return null;
        TLGen_Chat chat=MessagesController.getInstance(a).getChat(-did);
        return chat==null || !chat.broadcast || chat.noforwards || ChatObject.isNotInChat(chat)
                || android.text.TextUtils.isEmpty(ChatObject.getPublicUsername(chat)) ? null : chat;
    }
    private static boolean eligible(int a,long user,long did,MessageObject msg) {
        if (msg==null || msg.currentAccount!=a || msg.messageOwner==null || msg.getDialogId()!=did
                || !msg.messageOwner.post || msg.deleted || msg.getId()<=0 || msg.messageOwner.noforwards
                || msg.messageOwner.ttl_period>0 || msg.messageOwner.ttl>0 || msg.messageOwner.action!=null
                || msg.scheduled || msg.preview || msg.isRestrictedMessage || msg.isSponsored() || msg.isEphemeral()
                || msg.isSecretMedia() || msg.isPaid() || msg.hasMediaSpoilers() || !msg.canForwardMessage()) return false;
        if (msg.messageOwner.entities!=null) for (TLRPC.MessageEntity e:msg.messageOwner.entities)
            if (e instanceof TLRPC.TL_messageEntitySpoiler) return false;
        Context c=ApplicationLoader.applicationContext;
        return !VentrySettings.isFullyHiddenIncomingMessage(c,a,msg) && !VentrySettings.isMaskedIncomingMessage(c,a,msg)
                && !VentrySettings.hideOrdinaryHistoryMessage(c,a,true,msg)
                && !VentrySettings.hideSearchSpam(VentrySettings.searchFilter(c,user),a,msg);
    }
    private static String preview(MessageObject msg,boolean display) {
        String raw=msg.messageOwner.message;
        if (raw!=null && !raw.trim().isEmpty()) {
            int end=raw.offsetByCodePoints(0,Math.min(PREVIEW_LIMIT,raw.codePointCount(0,raw.length())));
            return raw.substring(0,end).replace('\r',' ').replace('\n',' ')+(display && end<raw.length()?"…":"");
        }
        if (msg.isVideo()) return Port120.tr("Видео","Video");
        if (msg.isPhoto()) return Port120.tr("Фото","Photo");
        if (msg.isVoice()) return Port120.tr("Голосовое сообщение","Voice message");
        if (msg.isMusic()) return Port120.tr("Музыка","Music");
        if (msg.isGif()) return "GIF";
        return msg.getDocument()!=null ? Port120.tr("Файл","File") : "#"+msg.getId();
    }
    public static void record(int a,MessageObject msg) {
        if (msg==null || msg.currentAccount!=a || msg.messageOwner==null || !msg.messageOwner.post) return;
        long user=Port120.owner(a), did=msg.getDialogId();
        if (msg.getGroupId()!=0) {
            BaseFragment current=LaunchActivity.getLastFragmentIncludeMainTabs();
            if (!(current instanceof ChatActivity) || current.getCurrentAccount()!=a) return;
            MessageObject.GroupedMessages album=((ChatActivity)current).getValidGroupedMessage(msg);
            if (album==null || album.messages.isEmpty()) return;
            MessageObject first=null;
            for (MessageObject part:album.messages) {
                if (!eligible(a,user,did,part)) return;
                if (first==null || (android.text.TextUtils.isEmpty(first.messageOwner.message)
                        && !android.text.TextUtils.isEmpty(part.messageOwner.message))) first=part;
            }
            msg=first;
        }
        final MessageObject post=msg;
        int id=post.getId();
        String key=user+"/"+did+"/"+id;
        long now=System.currentTimeMillis();
        Long last=seen.get(key);
        long throttle=previousChannel.getOrDefault(user,0L)==did ? 120000L : 3000L;
        if (last!=null && now>=last && now-last<throttle) return;
        if (channel(a,user,did)==null || !eligible(a,user,did,post)) return;
        synchronized (seen) {
            if(seen.size()>=2000) seen.remove(seen.keySet().iterator().next());
            seen.put(key,now);
        }
        previousChannel.put(user,did);
        String label=preview(post,false);
        worker.execute(()->{
            try {
                if(channel(a,user,did)==null || !Long.valueOf(now).equals(seen.get(key))
                        || post.deleted || post.messageOwner==null || post.messageOwner.noforwards) return;
                db().execSQL("INSERT OR REPLACE INTO reads VALUES(?,?,?,?,?)",new Object[]{user,did,id,now,label});
                prune(user);
            } catch (RuntimeException error) { FileLog.e(error); }
        });
    }
    public static void forgetDeleted(int account, long channel, List<?> values) {
        if (channel <= 0 || values == null || values.isEmpty()) return;
        long user = Port120.owner(account);
        if (user <= 0) return;
        // NotificationCenter owns the original list. Never retain it across threads.
        ArrayList<Integer> ids = new ArrayList<>();
        for (Object value : values) {
            if (!(value instanceof Integer) || (Integer)value <= 0) continue;
            ids.add((Integer)value);
            seen.remove(user+"/"+(-channel)+"/"+value);
        }
        if (ids.isEmpty()) return;
        invalidate(user);
        worker.execute(() -> {
            try {
                if (!hasDatabase()) return;
                SQLiteDatabase store = db();
                store.beginTransaction();
                try {
                    for (int id : ids) store.delete("reads","owner=? AND peer=? AND mid=?",
                            new String[]{""+user,""+(-channel),""+id});
                    store.setTransactionSuccessful();
                } finally { store.endTransaction(); }
            } catch (RuntimeException error) { FileLog.e(error); }
        });
    }
    private static boolean hasDatabase() {
        return db != null || new java.io.File(ApplicationLoader.applicationContext.getNoBackupFilesDir(),
                "maku-reads.db").isFile();
    }
    public static void clear(long user){
        if (user <= 0) return;
        invalidate(user);
        previousChannel.remove(user);
        String prefix=user+"/";
        seen.keySet().removeIf(k -> k.startsWith(prefix));
        worker.execute(()->{try { if (hasDatabase()) db().delete("reads","owner=?",new String[]{""+user}); } catch(RuntimeException e){FileLog.e(e);}});
    }
    static class Row {
        long peer,date;
        int id;
        String label;
    }
    private static class PostView extends LinearLayout {
        final BackupImageView avatar,thumb;
        final TextView label;
        volatile Row bound;
        PostView(Context c) {
            super(c);
            setGravity(android.view.Gravity.CENTER_VERTICAL);
            int pad=AndroidUtilities.dp(10),size=AndroidUtilities.dp(44);
            setPadding(pad,pad,pad,pad);
            avatar=new BackupImageView(c); avatar.setRoundRadius(size/2);
            addView(avatar,size,size);
            label=new TextView(c); label.setPaddingRelative(pad,0,pad,0);
            label.setMaxLines(4); label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            addView(label,new LinearLayout.LayoutParams(0,-2,1));
            thumb=new BackupImageView(c); thumb.setRoundRadius(AndroidUtilities.dp(6));
            addView(thumb,size,size);
        }
        void bind(Row row,int a,long user,java.util.function.BooleanSupplier valid) {
            bound=row;
            thumb.setImageDrawable(null); thumb.setVisibility(GONE);
            avatar.setImageDrawable(null); avatar.setVisibility(GONE);
            label.setText(Port120.tr("Нет записей","No posts"));
            if (row==null) return;
            TLGen_Chat chat=channel(a,user,row.peer);
            if (chat==null) return;
            AvatarDrawable fallback=new AvatarDrawable();
            fallback.setInfo(a,chat);
            avatar.setForUserOrChat(chat,fallback); avatar.setVisibility(VISIBLE);
            String header=chat.title+" · "+android.text.format.DateUtils.getRelativeTimeSpanString(row.date)+"\n";
            label.setText(header+"#"+row.id);
            // getMessage waits on Telegram's storage queue. Never call it on that queue or the UI thread.
            previews.execute(()->{
                if (bound!=row || Port120.owner(a)!=user) return;
                try {
                    TLRPC.Message source=MessagesStorage.getInstance(a).getMessage(row.peer,row.id);
                    if (source==null || source.id!=row.id) return;
                    MessageObject msg=new MessageObject(a,source,false,false);
                    AndroidUtilities.runOnUIThread(()->{
                        if (bound!=row || !valid.getAsBoolean() || channel(a,user,row.peer)==null
                                || !eligible(a,user,row.peer,msg)) return;
                        label.setText(header+preview(msg,true));
                        TLRPC.Photo photo=msg.isPhoto()?msg.getPhoto():null;
                        TLRPC.Document video=msg.isVideo()?msg.getDocument():null;
                        ArrayList<TLRPC.PhotoSize> sizes=photo!=null?photo.sizes:video!=null?video.thumbs:null;
                        if (sizes==null || sizes.isEmpty()) return;
                        TLRPC.PhotoSize size=FileLoader.getClosestPhotoSizeWithSize(sizes,100);
                        if (size==null || size.w>320 || size.h>320) return;
                        ImageLocation loc=photo!=null?ImageLocation.getForPhoto(size,photo):ImageLocation.getForDocument(size,video);
                        if (loc==null) return;
                        thumb.setImage(loc,"44_44",(android.graphics.drawable.Drawable)null,msg);
                        thumb.setVisibility(VISIBLE);
                    });
                } catch (RuntimeException error) { FileLog.e(error); }
            });
        }
    }
    private static void forgetChannel(long user,long did) {
        invalidate(user);
        String prefix=user+"/"+did+"/";
        seen.keySet().removeIf(k->k.startsWith(prefix));
        worker.execute(()->{
            try { if (hasDatabase()) db().delete("reads","owner=? AND peer=?",new String[]{""+user,""+did}); }
            catch(RuntimeException e) { FileLog.e(e); }
        });
    }
    public static void show(BaseFragment parent,int a) {
        long user=Port120.owner(a);
        Context c=parent.getParentActivity();
        if(c==null||user<=0||parent.getCurrentAccount()!=a||UserConfig.selectedAccount!=a) return;
        if(!Port120.flag(a,"recentReadPostsEnabled",false)||VentrySettings.streamerForAccount(c,a)) {
            Toast.makeText(c,Port120.tr("Включите историю и выключите режим стримера","Enable history and disable streamer mode"),Toast.LENGTH_LONG).show();
            return;
        }
        long token=invalidate(user);
        java.util.function.BooleanSupplier live=()->token==revision(user) && parent.getParentActivity()==c
                && parent.getCurrentAccount()==a && !parent.isPaused() && UserConfig.selectedAccount==a
                && user==Port120.owner(a) && Port120.flag(a,"recentReadPostsEnabled",false)
                && !VentrySettings.streamerForAccount(c,a);
        worker.execute(()->{
            ArrayList<Row> rows=new ArrayList<>();
            try {
                prune(user);
                try(Cursor cur=db().rawQuery("SELECT peer,mid,viewed,preview FROM reads WHERE owner=? ORDER BY viewed DESC,rowid DESC LIMIT 2000",new String[]{""+user})){
                    while(cur.moveToNext()){
                        Row r=new Row(); r.peer=cur.getLong(0);r.id=cur.getInt(1);r.date=cur.getLong(2);r.label=cur.getString(3);rows.add(r);
                    }
                }
            }catch(RuntimeException e){ FileLog.e(e); AndroidUtilities.runOnUIThread(()->{if(live.getAsBoolean()) Toast.makeText(c,Port120.tr("История недоступна","History unavailable"),Toast.LENGTH_SHORT).show();});return; }
            AndroidUtilities.runOnUIThread(()->{
                if(!live.getAsBoolean()) return;
                LinearLayout body=new LinearLayout(c); body.setOrientation(LinearLayout.VERTICAL);
                EditText search=new EditText(c); search.setHint(Port120.tr("Поиск по тексту и каналам","Search text and channels"));search.setSingleLine(true);body.addView(search);
                Map<Long,Integer> counts=new LinkedHashMap<>();
                Map<Long,TLGen_Chat> channelsById=new HashMap<>();
                List<Row> visible=new ArrayList<>();
                for(Row r:rows){
                    if (!channelsById.containsKey(r.peer)) channelsById.put(r.peer,channel(a,user,r.peer));
                    TLGen_Chat channel=channelsById.get(r.peer);
                    if(channel==null)continue;
                    counts.put(r.peer,counts.getOrDefault(r.peer,0)+1);
                    r.label=channel.title+" @"+ChatObject.getPublicUsername(channel)+" #"+r.id+" "+r.label;
                    visible.add(r);
                }
                List<Long> top=new ArrayList<>(counts.keySet());top.sort((x,y)->Integer.compare(counts.get(y),counts.get(x)));
                List<String> names=new ArrayList<>();names.add(Port120.tr("Все каналы","All channels")+" · "+visible.size());
                for(long did:top) names.add(channelsById.get(did).title+" · "+counts.get(did));
                Spinner channels=new Spinner(c); channels.setAdapter(new ArrayAdapter<>(c,android.R.layout.simple_spinner_dropdown_item,names));body.addView(channels);
                ListView list=new ListView(c);body.addView(list,new LinearLayout.LayoutParams(-1,AndroidUtilities.dp(360)));
                List<Row> results=new ArrayList<>();
                AlertDialog dialog=new AlertDialog.Builder(c).setTitle(Port120.tr("Недавно прочитанные","Recently read")).setView(body)
                        .setNegativeButton(android.R.string.cancel,null).create();
                BaseAdapter adapter=new BaseAdapter(){
                    public int getCount(){return Math.max(1,results.size());}
                    public Row getItem(int i){return i>=0 && i<results.size()?results.get(i):null;}
                    public long getItemId(int i){return i;}
                    public View getView(int i,View convert,ViewGroup container){
                        PostView v=convert instanceof PostView?(PostView)convert:new PostView(c);
                        v.bind(getItem(i),a,user,()->live.getAsBoolean() && dialog.isShowing());
                        return v;
                    }
                };
                list.setAdapter(adapter);
                Runnable filter=()->{
                    results.clear();
                    String q=search.getText().toString().toLowerCase(Locale.ROOT);
                    int pos=channels.getSelectedItemPosition();
                    for(Row r:visible) if((pos<=0 || r.peer==top.get(pos-1)) && r.label.toLowerCase(Locale.ROOT).contains(q)){
                        results.add(r);
                    }
                    adapter.notifyDataSetChanged();
                };
                search.addTextChangedListener(new android.text.TextWatcher(){
                    public void onTextChanged(CharSequence s,int start,int before,int count){filter.run();}
                    public void beforeTextChanged(CharSequence s,int start,int count,int after){}
                    public void afterTextChanged(android.text.Editable e){}
                });
                channels.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
                    public void onItemSelected(AdapterView<?> v,android.view.View item,int pos,long id){filter.run();}
                    public void onNothingSelected(AdapterView<?> v){}
                });
                filter.run();
                list.setOnItemClickListener((v,item,pos,id)->{
                    Row r=(Row)adapter.getItem(pos);
                    if(r==null || !live.getAsBoolean() || channel(a,user,r.peer)==null || ((PostView)item).bound!=r)return;
                    Bundle args=new Bundle();args.putLong("chat_id",-r.peer);args.putInt("message_id",r.id);
                    if (!MessagesController.getInstance(a).checkCanOpenChat(args,parent)) return;
                    ChatActivity chat=new ChatActivity(args); chat.setCurrentAccount(a);
                    dialog.dismiss(); parent.presentFragment(chat);
                });
                final AlertDialog[] removal=new AlertDialog[1];
                list.setOnItemLongClickListener((v,item,pos,id)->{
                    Row r=(Row)adapter.getItem(pos);
                    if(r==null || !live.getAsBoolean() || ((PostView)item).bound!=r)return true;
                    AlertDialog remove=new AlertDialog.Builder(c)
                            .setTitle(Port120.tr("Удалить из локальной истории?","Remove from local history?"))
                            .setItems(new String[]{Port120.tr("Только этот пост","Only this post"),
                                    Port120.tr("Все записи канала","All posts from this channel")},(d,which)->{
                                if(!live.getAsBoolean() || !dialog.isShowing())return;
                                if(which==0) forgetDeleted(a,-r.peer,Collections.singletonList(r.id));
                                else if(which==1) forgetChannel(user,r.peer);
                                dialog.dismiss();
                                AndroidUtilities.runOnUIThread(()->{
                                    if (parent.getParentActivity()==c && !parent.isPaused()
                                            && user==Port120.owner(a) && UserConfig.selectedAccount==a)show(parent,a);
                                });
                            }).setNegativeButton(android.R.string.cancel,null).create();
                    removal[0]=remove;
                    remove.show();
                    return true;
                });
                open.put(user,new WeakReference<>(dialog));
                parent.showDialog(dialog,d->{
                    if(removal[0]!=null && removal[0].isShowing())removal[0].dismiss();
                });
            });
        });
    }
}
