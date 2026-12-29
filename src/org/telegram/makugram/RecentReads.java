// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.makugram;

import android.app.AlertDialog;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Bundle;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;
import org.telegram.messenger.*;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ChatActivity;

public final class RecentReads {
    private static final ExecutorService worker = Executors.newSingleThreadExecutor();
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
    static void prune(long owner,int hours) {
        db().execSQL("DELETE FROM reads WHERE owner=? AND (viewed<? OR rowid IN (SELECT rowid FROM reads WHERE owner=? ORDER BY viewed DESC LIMIT -1 OFFSET 2000))",
                new Object[]{owner,System.currentTimeMillis()-PortPolicy.hours(hours)*3600000L,owner});
    }
    private static final Map<String,Long> seen=new LinkedHashMap<>();
    private static boolean allowed(int a,long user,long did) {
        return did<0 && user>0 && user==Port120.owner(a) && Port120.flag(a,"recentReadPostsEnabled",false)
                && !MakuSettings.streamerForAccount(ApplicationLoader.applicationContext,a) && !MakuDialogs.isSecret(a,did);
    }
    public static void record(int a,MessageObject msg) {
        if (msg==null || msg.currentAccount!=a || msg.messageOwner==null || !msg.messageOwner.post ||
                msg.getId()<=0 || msg.messageOwner.noforwards || msg.isSponsored() || msg.isEphemeral()
                || msg.needDrawBluredPreview() || msg.isHiddenSensitive() || msg.isSecretMedia()) return;
        long user=Port120.owner(a), did=msg.getDialogId();
        int id=msg.getId();
        String key=user+"/"+did+"/"+id;
        long now=System.currentTimeMillis();
        Long last=seen.get(key);
        if (last!=null && now-last<60000) return;
        if(!allowed(a,user,did)) return;
        TLRPC.Chat chat=MessagesController.getInstance(a).getChat(-did);
        if(chat==null || chat.noforwards || !chat.broadcast || ChatObject.isNotInChat(chat)) return;
        Context c=ApplicationLoader.applicationContext;
        if(MakuSettings.isFullyHiddenIncomingMessage(c,a,msg)||MakuSettings.isMaskedIncomingMessage(c,a,msg)
                || MakuSettings.hideSearchSpam(MakuSettings.searchFilter(c,user),a,msg)) return;
        if(seen.size()>=256) seen.remove(seen.keySet().iterator().next());
        seen.put(key,now);
        String raw=msg.messageOwner.message;
        if (msg.messageOwner.entities != null) {
            for (TLRPC.MessageEntity e:msg.messageOwner.entities) if(e instanceof TLRPC.TL_messageEntitySpoiler) raw="";
        }
        String preview=raw==null?"":raw.substring(0,Math.min(240,raw.length())).replace('\n',' ');
        int hours=MakuSettings.prefs(c,user).getInt("recentReadPostsRetentionHours",168);
        worker.execute(()->{
            try {
                if (user!=Port120.owner(a)||!Port120.flag(a,"recentReadPostsEnabled",false)) return;
                db().execSQL("INSERT OR REPLACE INTO reads VALUES(?,?,?,?,?)",new Object[]{user,did,id,now,preview});
                prune(user,hours);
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
        String prefix=user+"/";
        seen.keySet().removeIf(k -> k.startsWith(prefix));
        worker.execute(()->{try { if (hasDatabase()) db().delete("reads","owner=?",new String[]{""+user}); } catch(RuntimeException e){FileLog.e(e);}});
    }
    static class Row {
        long peer,date;
        int id;
        String label;
    }
    public static void show(BaseFragment parent,int a) {
        long user=Port120.owner(a);
        Context c=parent.getParentActivity();
        if(c==null||user<=0||parent.getCurrentAccount()!=a) return;
        if(!Port120.flag(a,"recentReadPostsEnabled",false)||MakuSettings.streamerForAccount(c,a)) {
            Toast.makeText(c,Port120.tr("Включите историю и выключите режим стримера","Enable history and disable streamer mode"),Toast.LENGTH_LONG).show();
            return;
        }
        int hours=MakuSettings.prefs(c,user).getInt("recentReadPostsRetentionHours",168);
        worker.execute(()->{
            ArrayList<Row> rows=new ArrayList<>();
            try {
                prune(user,hours);
                try(Cursor cur=db().rawQuery("SELECT peer,mid,viewed,preview FROM reads WHERE owner=? ORDER BY viewed DESC LIMIT 2000",new String[]{""+user})){
                    while(cur.moveToNext()){
                        Row r=new Row(); r.peer=cur.getLong(0);r.id=cur.getInt(1);r.date=cur.getLong(2);r.label=cur.getString(3);rows.add(r);
                    }
                }
            }catch(RuntimeException e){ FileLog.e(e); AndroidUtilities.runOnUIThread(()->Toast.makeText(c,Port120.tr("История недоступна","History unavailable"),Toast.LENGTH_SHORT).show());return; }
            AndroidUtilities.runOnUIThread(()->{
                if(parent.getParentActivity()!=c || parent.isPaused() || user!=Port120.owner(a)) return;
                LinearLayout body=new LinearLayout(c); body.setOrientation(LinearLayout.VERTICAL);
                EditText search=new EditText(c); search.setHint(Port120.tr("Поиск по тексту и каналам","Search text and channels"));search.setSingleLine(true);body.addView(search);
                Map<Long,Integer> counts=new HashMap<>();
                List<Row> visible=new ArrayList<>();
                for(Row r:rows){
                    TLRPC.Chat channel=MessagesController.getInstance(a).getChat(-r.peer);
                    if(channel==null||channel.noforwards||ChatObject.isNotInChat(channel)||!allowed(a,user,r.peer))continue;
                    counts.put(r.peer,counts.getOrDefault(r.peer,0)+1);
                    r.label=channel.title+"  ·  "+android.text.format.DateUtils.getRelativeTimeSpanString(r.date)+"\n"+(r.label.isEmpty()?"#"+r.id:r.label);
                    visible.add(r);
                }
                List<Long> top=new ArrayList<>(counts.keySet());top.sort((x,y)->Integer.compare(counts.get(y),counts.get(x)));
                List<String> names=new ArrayList<>();names.add(Port120.tr("Все каналы","All channels")+" · "+visible.size());
                for(long did:top) names.add(MessagesController.getInstance(a).getChat(-did).title+" · "+counts.get(did));
                Spinner channels=new Spinner(c); channels.setAdapter(new ArrayAdapter<>(c,android.R.layout.simple_spinner_dropdown_item,names));body.addView(channels);
                ListView list=new ListView(c);body.addView(list,new LinearLayout.LayoutParams(-1,AndroidUtilities.dp(360)));
                List<Row> results=new ArrayList<>();
                Runnable filter=()->{
                    results.clear(); List<String> labels=new ArrayList<>();
                    String q=search.getText().toString().toLowerCase(Locale.ROOT);
                    int pos=channels.getSelectedItemPosition();
                    for(Row r:visible) if((pos<=0 || r.peer==top.get(pos-1)) && r.label.toLowerCase(Locale.ROOT).contains(q)){
                        results.add(r);labels.add(r.label);
                    }
                    if(labels.isEmpty()) labels.add(Port120.tr("Нет записей","No posts"));
                    list.setAdapter(new ArrayAdapter<>(c,android.R.layout.simple_list_item_1,labels));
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
                AlertDialog dialog=new AlertDialog.Builder(c).setTitle(Port120.tr("Недавно прочитанные","Recently read")).setView(body)
                        .setNegativeButton(android.R.string.cancel,null).create();
                list.setOnItemClickListener((v,item,pos,id)->{
                    if(pos>=results.size())return;
                    Row r=results.get(pos);
                    TLRPC.Chat latest=MessagesController.getInstance(a).getChat(-r.peer);
                    if(!allowed(a,user,r.peer)||parent.isPaused()||UserConfig.selectedAccount!=a
                            ||latest==null||latest.noforwards||ChatObject.isNotInChat(latest))return;
                    Bundle args=new Bundle();args.putLong("chat_id",-r.peer);args.putInt("message_id",r.id);
                    dialog.dismiss(); parent.presentFragment(new ChatActivity(args));
                });
                parent.showDialog(dialog);
            });
        });
    }
}
