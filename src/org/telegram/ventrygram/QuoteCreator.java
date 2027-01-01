/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.ventrygram;

import static org.telegram.ventrygram.LiveWallpaper.toast;
import static org.telegram.ventrygram.LiveWallpaper.tr;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.*;
import android.net.Uri;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;
import android.text.TextUtils;
import android.widget.*;
import java.io.*;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.WeakHashMap;
import org.telegram.messenger.*;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ChatActivity;

/** Square PNGs of eligible conversations. Recheck all selected rows before each export. */
public final class QuoteCreator {
    private static final int SAVE = 21815;
    private static final int BACKGROUND=21819;
    private static final WeakHashMap<BaseFragment, Pending> pending = new WeakHashMap<>();

    private static final class Row {
        final MessageObject source;
        final String text, who, name, time;
        final boolean outgoing;
        final int edit;
        final TLRPC.FileLocation portrait;
        final long sender;
        Bitmap image,avatar;
        Row(MessageObject source,String who) {
            this.source = source;
            this.text = body(source);
            this.edit = source.messageOwner.edit_date;
            this.time = new java.text.SimpleDateFormat("HH:mm",java.util.Locale.getDefault())
                    .format(new java.util.Date(source.messageOwner.date*1000L));
            this.name = sender(source,who);
            this.sender = source.getFromChatId();
            this.portrait = location(source);
            this.outgoing = source.isOutOwner();
            this.who = who;
        }
    }

    private static final class Pending {
        final ArrayList<Row> rows;
        final long owner;
        QuoteBoard.Scene scene;
        Pending(ArrayList<Row> rows, long owner) {
            this.rows=rows; this.owner=owner;
        }
        boolean valid(ChatActivity chat) {
            if (owner<=0 || chat.getParentActivity()==null || UserConfig.selectedAccount!=chat.getCurrentAccount()
                    || UserConfig.getInstance(chat.getCurrentAccount()).getClientUserId()!=owner) return false;
            for (Row r:rows) {
                if (!chat.messages.contains(r.source) || !usable(chat,r.source)
                        || r.edit!=r.source.messageOwner.edit_date || !r.text.equals(body(r.source))
                        || r.sender!=r.source.getFromChatId() || !r.name.equals(sender(r.source,r.who))) return false;
                if(scene!=null && scene.names && r.avatar!=null){
                    TLRPC.FileLocation current=location(r.source);
                    if(current==null || current.volume_id!=r.portrait.volume_id
                            || current.local_id!=r.portrait.local_id)return false;
                }
            }
            return !rows.isEmpty();
        }
    }

    private static String body(MessageObject msg){
        return msg.messageOwner.message==null ? "" : msg.messageOwner.message;
    }
    private static boolean usable(ChatActivity chat,MessageObject msg){
        if (msg.deleted || msg.isHiddenSensitive() || !LiveWallpaper.readable(chat,msg)
                || VentrySettings.isMaskedIncomingMessage(chat.getParentActivity(),msg.currentAccount,msg))return false;
        long sender=msg.getFromChatId();
        if(VentryDialogs.isSecret(msg.currentAccount,sender))return false;
        if(sender<=0)return true;
        TLGen_User u=MessagesController.getInstance(msg.currentAccount).getUser(sender);
        return !VentrySettings.isFullyHiddenUser(chat.getParentActivity(),msg.currentAccount,u)
                && !VentrySettings.isMaskedUser(chat.getParentActivity(),msg.currentAccount,u);
    }
    private static TLRPC.FileLocation location(MessageObject msg){
        MessagesController mc=MessagesController.getInstance(msg.currentAccount);
        long from=msg.getFromChatId();
        if(from>0){
            TLGen_User user=mc.getUser(from);
            return user!=null && user.photo!=null?user.photo.photo_small:null;
        }
        TLGen_Chat group=from<0?mc.getChat(-from):null;
        return group!=null && group.photo!=null?group.photo.photo_small:null;
    }
    private static Bitmap portrait(Row row){
        TLRPC.FileLocation location=row.portrait;
        if(location==null || location.local_id==0 || location.volume_id==0)return null;
        try{
            File path=FileLoader.getInstance(row.source.currentAccount).getPathToAttach(location,true);
            if(path!=null && path.isFile())return decode(()->new FileInputStream(path),160);
        }catch(RuntimeException ignored){}
        return null;
    }
    private static String sender(MessageObject msg,String alias) {
        long id=msg.getFromChatId();
        MessagesController mc=MessagesController.getInstance(msg.currentAccount);
        if(id>0){
            TLGen_User u=mc.getUser(id);
            if(u!=null){
                String full=((u.first_name==null?"":u.first_name)+" "+(u.last_name==null?"":u.last_name)).trim();
                if(!full.isEmpty())return full;
            }
        }else if(id<0){
            TLGen_Chat group=mc.getChat(-id);
            if(group!=null && !TextUtils.isEmpty(group.title))return group.title;
        }
        return alias;
    }
    private interface Source {InputStream open() throws IOException;}
    private static Bitmap decode(Source bytes,int edge){
        try {
            BitmapFactory.Options opts=new BitmapFactory.Options();
            opts.inJustDecodeBounds=true;
            try(InputStream in=bytes.open()){BitmapFactory.decodeStream(in,null,opts);}
            int side=Math.max(opts.outWidth,opts.outHeight);
            if(side<=0 || side>32768)return null;
            opts.inJustDecodeBounds=false;
            opts.inSampleSize=1;
            while(side/opts.inSampleSize>edge)opts.inSampleSize*=2;
            try(InputStream in=bytes.open()){return BitmapFactory.decodeStream(in,null,opts);}
        }catch(IOException|RuntimeException|OutOfMemoryError bad){return null;}
    }
    private static Bitmap thumbnail(MessageObject msg){
        if(msg.type==MessageObject.TYPE_TEXT)return null;
        FileLoader loader=FileLoader.getInstance(msg.currentAccount);
        try {
            if(msg.type==MessageObject.TYPE_PHOTO){
                File photo=loader.getPathToMessage(msg.messageOwner);
                if(photo!=null && photo.isFile())return decode(()->new FileInputStream(photo),768);
            }
            if(msg.photoThumbs!=null){
                TLRPC.PhotoSize size=FileLoader.getClosestPhotoSizeWithSize(msg.photoThumbs,480);
                if(size!=null)for(boolean cache:new boolean[]{true,false}){
                    File file=loader.getPathToAttach(size,cache);
                    if(file!=null && file.isFile())return decode(()->new FileInputStream(file),640);
                }
            }
        }catch(RuntimeException ignored){}
        return null;
    }

    public static void open(ChatActivity chat) {
        Activity host=chat.getParentActivity();
        if (host==null) return;
        long user=UserConfig.getInstance(chat.getCurrentAccount()).getClientUserId();
        ArrayList<Row> rows=new ArrayList<>();
        HashMap<Long,String> aliases=new HashMap<>();
        ArrayList<MessageObject> ordered=new ArrayList<>(chat.messages);
        ordered.removeIf(m -> m==null || m.messageOwner==null || m.getId()<=0 || m.getDialogId()!=chat.getDialogId());
        ordered.sort((a,b) -> Integer.compare(b.getId(),a.getId()));
        for (int i=0;i<Math.min(10,ordered.size());i++) {
            MessageObject msg=ordered.get(i);
            if (!usable(chat,msg)) continue;
            if (msg.type==MessageObject.TYPE_TEXT) {
                if (body(msg).trim().isEmpty())continue;
            } else if(msg.type!=MessageObject.TYPE_PHOTO && msg.type!=MessageObject.TYPE_VIDEO && !msg.isGif())continue;
            String name=msg.isOutOwner() ? tr("Я","Me") : aliases.computeIfAbsent(msg.getFromChatId(),
                    sender -> tr("Собеседник ","Sender ")+(aliases.size()+1));
            rows.add(new Row(msg,name));
        }
        LiveWallpaper.IO.execute(()->{
            for(Row r:rows){
                r.image=thumbnail(r.source);
                r.avatar=portrait(r);
            }
            LiveWallpaper.MAIN.post(()->{
                if(chat.getParentActivity()!=host||chat.isPaused()||UserConfig.selectedAccount!=chat.getCurrentAccount()
                        || user<=0||Port120.owner(chat.getCurrentAccount())!=user)return;
                rows.removeIf(r->!usable(chat,r.source)||!chat.messages.contains(r.source)
                        ||r.edit!=r.source.messageOwner.edit_date || !r.text.equals(body(r.source))
                        ||(r.image==null && r.text.trim().isEmpty()));
                choose(chat,host,user,rows);
            });
        });
    }

    private static void choose(ChatActivity chat,Activity host,long user,ArrayList<Row> rows){
        if (rows.isEmpty()) {
            toast(host,tr("В последних 10 сообщениях нет доступных реплик","No usable messages in the last ten messages"));
            return;
        }
        Collections.reverse(rows);
        boolean[] chosen=new boolean[rows.size()];
        CharSequence[] preview=new CharSequence[rows.size()];
        for (int i=0;i<rows.size();i++) {
            Row row=rows.get(i);
            int chars=row.text.codePointCount(0,row.text.length());
            preview[i]=row.who+" · "+row.time+" "+(row.image==null?"":"▣ ")+(chars>90 ? row.text.substring(0,row.text.offsetByCodePoints(0,90))+"…" : row.text);
            chosen[i]=i==rows.size()-1;
        }
        chat.showDialog(new AlertDialog.Builder(host).setTitle(tr("Реплики для картинки","Messages to include"))
                .setMultiChoiceItems(preview,chosen,(d,i,on) -> chosen[i]=on)
                .setPositiveButton(tr("Предпросмотр","Preview"),(d,w) -> {
                    ArrayList<Row> selected=new ArrayList<>();
                    for (int i=0;i<chosen.length;i++) if (chosen[i]) selected.add(rows.get(i));
                    Pending item=new Pending(selected,user);
                    LiveWallpaper.MAIN.post(() -> {
                        if (item.valid(chat)) preview(chat,item);
                        else toast(host,tr("Проверьте выбор сообщений","Check the message selection"));
                    });
                }).setNegativeButton(android.R.string.cancel,null).create());
    }

    private static void preview(ChatActivity chat, Pending item) {
        Activity host=chat.getParentActivity();
        if (item.scene==null) {
            ArrayList<QuoteBoard.Layer> layers=new ArrayList<>();
            for(Row r:item.rows)layers.add(new QuoteBoard.Layer(r.text,r.who,r.name,r.time,r.outgoing,r.image,r.avatar));
            try{item.scene=new QuoteBoard.Scene(layers);}
            catch(OutOfMemoryError|IllegalArgumentException bad){
                toast(host,tr("Выберите меньше сообщений","Select fewer messages"));return;
            }
        }
        QuoteBoard.Scene scene=item.scene;
        LinearLayout body=new LinearLayout(host);
        body.setOrientation(LinearLayout.VERTICAL);
        QuoteBoard board=new QuoteBoard(host,scene);
        int height=host.getResources().getDisplayMetrics().heightPixels;
        int edge=Math.min(AndroidUtilities.dp(460),Math.round(height*.42f));
        board.setContentDescription(tr("Перетащите реплику для перемещения","Drag a message to move it"));
        LinearLayout.LayoutParams bounds=new LinearLayout.LayoutParams(-1,edge);
        bounds.gravity=android.view.Gravity.CENTER_HORIZONTAL;
        body.addView(board,bounds);
        TextView hint=new TextView(host);
        hint.setGravity(android.view.Gravity.CENTER);
        hint.setText(tr("Перетащите реплику. Нажмите, чтобы поднять её.","Drag to reposition. Tap to bring to front."));
        body.addView(hint);
        HorizontalScrollView bar=new HorizontalScrollView(host);
        LinearLayout buttons=new LinearLayout(host);bar.addView(buttons);body.addView(bar);
        AlertDialog dialog=new AlertDialog.Builder(host)
                .setView(body)
                .setNegativeButton(tr("Сохранить","Save"),(d,w) -> {
                    if (!item.valid(chat)) return;
                    Intent create=new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("image/png")
                            .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,"VentryGram.png");
                    pending.put(chat,item);
                    try { chat.startActivityForResult(create,SAVE); }
                    catch (RuntimeException e) { pending.remove(chat); fail(host); }
                })
                .setPositiveButton(tr("Поделиться","Share"),(d,w) -> {
                    if (item.valid(chat)) write(chat,item,null);
                }).create();
        command(buttons,"−10°",()->{scene.rotate(-10);board.invalidate();});
        command(buttons,"+10°",()->{scene.rotate(10);board.invalidate();});
        command(buttons,tr("Сброс","Reset"),()->{scene.reset();board.invalidate();});
        command(buttons,tr("Фон","Background"),()->{
            scene.color=(scene.color+1)%(QuoteBoard.TRANSPARENT+1);board.invalidate();
        });
        command(buttons,tr("Фото","Photo"),()->{
            if(!item.valid(chat))return;
            pending.put(chat,item);
            try{
                chat.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*")
                        .addCategory(Intent.CATEGORY_OPENABLE),BACKGROUND);
                dialog.dismiss();
            }catch(RuntimeException unavailable){pending.remove(chat);fail(host);}
        });
        CheckBox names=new CheckBox(host);names.setText(tr("Имена и аватары авторов","Sender names and photos"));
        names.setChecked(scene.names);
        names.setOnCheckedChangeListener((v,checked)->{
            scene.names=checked;
            if(checked && !item.valid(chat)){scene.names=false;dialog.dismiss();return;}
            board.invalidate();
        });
        body.addView(names);
        chat.showDialog(dialog);
    }
    private static void command(LinearLayout list,String title,Runnable run){
        Button b=new Button(list.getContext());
        b.setText(title);b.setAllCaps(false);b.setOnClickListener(v->run.run());list.addView(b);
    }

    static boolean result(BaseFragment parent,int request,int code,Intent data) {
        if(request==BACKGROUND){
            Pending item=pending.remove(parent);
            if(item==null || !(parent instanceof ChatActivity) || !item.valid((ChatActivity)parent))return true;
            Activity host=parent.getParentActivity();
            Uri uri=code==Activity.RESULT_OK && data!=null ? data.getData():null;
            LiveWallpaper.IO.execute(()->{
                Bitmap bg=uri!=null && "content".equals(uri.getScheme())
                        ? decode(()->host.getContentResolver().openInputStream(uri),1600):null;
                LiveWallpaper.MAIN.post(()->{
                    if(parent.getParentActivity()!=host || parent.isPaused() || !item.valid((ChatActivity)parent))return;
                    if(bg!=null){item.scene.photo=bg;item.scene.color=QuoteBoard.CUSTOM;}
                    else if(uri!=null)toast(host,tr("Не удалось открыть фото","Cannot open image"));
                    preview((ChatActivity)parent,item);
                });
            });
            return true;
        }
        if (request!=SAVE) return false;
        Pending item=pending.remove(parent);
        if (item!=null && code==Activity.RESULT_OK && data!=null && data.getData()!=null
                && "content".equals(data.getData().getScheme()) && parent instanceof ChatActivity
                && item.valid((ChatActivity)parent)) write((ChatActivity)parent,item,data.getData());
        return true;
    }

    private static void fail(Activity host) {
        toast(host,tr("Не удалось сохранить PNG","Could not save PNG"));
    }

    private static void write(ChatActivity chat,Pending item,Uri dest) {
        Activity host=chat.getParentActivity();
        LiveWallpaper.IO.execute(() -> {
            File share=dest==null ? LiveWallpaper.outgoing(host,".png") : null;
            try (OutputStream out=dest!=null ? host.getContentResolver().openOutputStream(dest)
                    : new FileOutputStream(share)) {
                Bitmap png=item.scene.png();
                if (png==null || out==null || !png.compress(Bitmap.CompressFormat.PNG,100,out)) throw new IOException();
            } catch (Exception | OutOfMemoryError bad) {
                if (share!=null) share.delete();
                LiveWallpaper.MAIN.post(() -> fail(host));
                return;
            }
            LiveWallpaper.MAIN.post(() -> {
                if (share==null) toast(host,tr("PNG сохранён","PNG saved"));
                else if (item.valid(chat) && !chat.isPaused()) LiveWallpaper.share(host,share,"image/png",null);
                else share.delete();
            });
        });
    }
}
