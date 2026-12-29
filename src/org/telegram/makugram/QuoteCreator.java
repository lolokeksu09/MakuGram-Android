/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

import static org.telegram.makugram.LiveWallpaper.toast;
import static org.telegram.makugram.LiveWallpaper.tr;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.*;
import android.net.Uri;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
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

/** Square PNGs of eligible plain text. Recheck all selected rows before each export. */
public final class QuoteCreator {
    private static final int SAVE = 21815;
    private static final int[] COLORS = {0xff20314a,0xff592457,0xff234e48,0xff743e38,
            0xff244885,0xff46326d,0xff2e3439,0xff141414};
    private static final WeakHashMap<BaseFragment, Pending> pending = new WeakHashMap<>();

    private static final class Row {
        final MessageObject source;
        final String text, who;
        Row(MessageObject source,String who) {
            this.source = source;
            this.text = source.messageOwner.message;
            this.who = who;
        }
    }

    private static final class Pending {
        final ArrayList<Row> rows;
        final long owner;
        final int color;
        Pending(ArrayList<Row> rows, long owner, int color) {
            this.rows=rows; this.owner=owner; this.color=color;
        }
        boolean valid(ChatActivity chat) {
            if (owner<=0 || chat.getParentActivity()==null || UserConfig.selectedAccount!=chat.getCurrentAccount()
                    || UserConfig.getInstance(chat.getCurrentAccount()).getClientUserId()!=owner) return false;
            for (Row r:rows) {
                if (!chat.messages.contains(r.source) || !LiveWallpaper.readable(chat,r.source)
                        || !r.text.equals(r.source.messageOwner.message)) return false;
            }
            return !rows.isEmpty();
        }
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
            if (msg.type!=MessageObject.TYPE_TEXT || !LiveWallpaper.readable(chat,msg)
                    || TextUtils.isEmpty(msg.messageOwner.message) || msg.messageOwner.message.trim().isEmpty()) continue;
            String name=msg.isOutOwner() ? tr("Я","Me") : aliases.computeIfAbsent(msg.getFromChatId(),
                    sender -> tr("Собеседник ","Sender ")+(aliases.size()+1));
            rows.add(new Row(msg,name));
        }
        if (rows.isEmpty()) {
            toast(host,tr("В последних 10 сообщениях нет доступного текста","No usable text in the last ten messages"));
            return;
        }
        Collections.reverse(rows);
        boolean[] chosen=new boolean[rows.size()];
        CharSequence[] preview=new CharSequence[rows.size()];
        for (int i=0;i<rows.size();i++) {
            Row row=rows.get(i);
            int chars=row.text.codePointCount(0,row.text.length());
            preview[i]=row.who+" · "+(chars>90 ? row.text.substring(0,row.text.offsetByCodePoints(0,90))+"…" : row.text);
            chosen[i]=i==rows.size()-1;
        }
        chat.showDialog(new AlertDialog.Builder(host).setTitle(tr("Реплики для картинки","Messages to include"))
                .setMultiChoiceItems(preview,chosen,(d,i,on) -> chosen[i]=on)
                .setPositiveButton(tr("Предпросмотр","Preview"),(d,w) -> {
                    ArrayList<Row> selected=new ArrayList<>();
                    for (int i=0;i<chosen.length;i++) if (chosen[i]) selected.add(rows.get(i));
                    Pending item=new Pending(selected,user,0);
                    LiveWallpaper.MAIN.post(() -> {
                        if (item.valid(chat)) preview(chat,item);
                        else toast(host,tr("Проверьте выбор сообщений","Check the message selection"));
                    });
                }).setNegativeButton(android.R.string.cancel,null).create());
    }

    private static void preview(ChatActivity chat, Pending item) {
        Activity host=chat.getParentActivity();
        Bitmap image;
        try { image=draw(item); }
        catch (OutOfMemoryError | IllegalArgumentException bad) { image=null; }
        if (image==null) {
            toast(host,tr("Текст не помещается. Выберите меньше сообщений.","The text does not fit. Select fewer messages."));
            return;
        }
        ImageView view=new ImageView(host);
        view.setAdjustViewBounds(true);
        view.setImageBitmap(image);
        view.setContentDescription(tr("Картинка из переписки","Conversation image"));
        final Bitmap picture=image;
        AlertDialog dialog=new AlertDialog.Builder(host)
                .setTitle(tr("Картинка","Image")+" · "+(item.color+1)+"/8")
                .setView(view)
                .setNeutralButton(tr("Другой фон","Next color"),(d,w) -> LiveWallpaper.MAIN.post(() -> {
                    if (item.valid(chat)) preview(chat,new Pending(item.rows,item.owner,(item.color+1)%COLORS.length));
                }))
                .setNegativeButton(tr("Сохранить","Save"),(d,w) -> {
                    if (!item.valid(chat)) return;
                    Intent create=new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("image/png")
                            .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,"MakuGram.png");
                    pending.put(chat,item);
                    try { chat.startActivityForResult(create,SAVE); }
                    catch (RuntimeException e) { pending.remove(chat); fail(host); }
                })
                .setPositiveButton(tr("Поделиться","Share"),(d,w) -> {
                    if (item.valid(chat)) write(chat,item,picture,null);
                }).create();
        chat.showDialog(dialog);
    }

    static boolean result(BaseFragment parent,int request,int code,Intent data) {
        if (request!=SAVE) return false;
        Pending item=pending.remove(parent);
        if (item!=null && code==Activity.RESULT_OK && data!=null && data.getData()!=null
                && "content".equals(data.getData().getScheme()) && parent instanceof ChatActivity
                && item.valid((ChatActivity)parent)) write((ChatActivity)parent,item,null,data.getData());
        return true;
    }

    private static void fail(Activity host) {
        toast(host,tr("Не удалось сохранить PNG","Could not save PNG"));
    }

    private static void write(ChatActivity chat,Pending item,Bitmap bitmap,Uri dest) {
        Activity host=chat.getParentActivity();
        LiveWallpaper.IO.execute(() -> {
            File share=dest==null ? LiveWallpaper.outgoing(host,".png") : null;
            try (OutputStream out=dest!=null ? host.getContentResolver().openOutputStream(dest)
                    : new FileOutputStream(share)) {
                Bitmap png=bitmap==null ? draw(item) : bitmap;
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

    private static Bitmap draw(Pending item) {
        TextPaint text=new TextPaint(Paint.ANTI_ALIAS_FLAG);
        text.setColor(Color.WHITE);
        Paint name=new Paint(Paint.ANTI_ALIAS_FLAG);
        name.setColor(0xffabe3ff);
        name.setTextSize(26);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        ArrayList<StaticLayout> blocks=new ArrayList<>();
        int total=0;
        for (int size=52;size>=24;size-=2) {
            blocks.clear();
            text.setTextSize(size);
            total=0;
            for (Row row:item.rows) {
                @SuppressWarnings("deprecation")
                StaticLayout layout=new StaticLayout(row.text,text,902, Layout.Alignment.ALIGN_NORMAL,1.08f,0,false);
                blocks.add(layout);
                total+=layout.getHeight()+57;
            }
            if (total<=948) break;
        }
        if (total>948) return null;
        Bitmap image=Bitmap.createBitmap(1080,1080,Bitmap.Config.ARGB_8888);
        Canvas c=new Canvas(image);
        Paint bg=new Paint();
        bg.setShader(new LinearGradient(0,0,1080,1080,COLORS[item.color],0xff080c16,Shader.TileMode.CLAMP));
        c.drawRect(0,0,1080,1080,bg);
        c.translate(89,(1080-total)*.5f);
        for (int i=0;i<blocks.size();i++) {
            c.drawText(item.rows.get(i).who,0,25,name);
            c.translate(0,36);
            blocks.get(i).draw(c);
            c.translate(0,blocks.get(i).getHeight()+21);
        }
        return image;
    }
}
