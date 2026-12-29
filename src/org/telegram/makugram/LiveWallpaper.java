/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import androidx.core.content.FileProvider;
import org.telegram.messenger.*;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.SizeNotifierFrameLayout;
import org.telegram.ui.Components.BackupImageView;

import java.io.*;
import java.util.ArrayList;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

/** Local wallpaper editor. A zero peer denotes this account's default. */
public final class LiveWallpaper {
    static final ExecutorService IO = Executors.newSingleThreadExecutor();
    static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final int PICK = 21814;
    private static final long MAX = 300L * 1024 * 1024;
    private static final WeakHashMap<BaseFragment, Long> requests = new WeakHashMap<>();
    private final BaseFragment parent;
    private final Activity host;
    private final long owner;
    private final long peer;
    private final int account;
    private final SharedPreferences preferences;

    private LiveWallpaper(BaseFragment parent) {
        this.parent = parent;
        host = parent.getParentActivity();
        account = parent.getCurrentAccount();
        owner = UserConfig.getInstance(account).getClientUserId();
        peer = parent instanceof ChatActivity ? ((ChatActivity)parent).getDialogId() : 0;
        preferences = MakuSettings.prefs(host, owner);
    }

    static String tr(String ru, String en) {
        return "ru".equals(LocaleController.getInstance().getCurrentLocale().getLanguage()) ? ru : en;
    }

    static void toast(Context host, String message) {
        Toast.makeText(host, message, Toast.LENGTH_SHORT).show();
    }

    private boolean current() {
        return owner > 0 && parent.getParentActivity() == host && !host.isFinishing()
                && parent.getCurrentAccount() == account && UserConfig.selectedAccount == account
                && UserConfig.getInstance(account).getClientUserId() == owner
                && (!(parent instanceof ChatActivity) || ((ChatActivity)parent).getDialogId() == peer);
    }

    static boolean readable(ChatActivity chat, MessageObject message) {
        int acc = chat.getCurrentAccount();
        Context c = chat.getParentActivity();
        long did = chat.getDialogId();
        if (c == null || chat.isSecretChat() || chat.isPeerNoForwards() || MakuDialogs.isSecret(acc,did)
                || MakuSettings.streamerForAccount(c,acc) || did == 777000 || did == 489000 || did == 489001
                || message == null || message.currentAccount != acc || message.messageOwner == null
                || message.getDialogId() != did || message.getId() <= 0 || message.isDateObject
                || message.isSponsored() || message.isSecretMedia() || message.isPaid() || message.isEphemeral()
                || message.isRoundVideo() || message.isStory() || message.isRestrictedMessage
                || message.isEditing() || message.isSending() || !message.canForwardMessage()
                || message.messageOwner.action != null || message.messageOwner.ttl_period > 0 || message.messageOwner.ttl > 0
                || message.hasMediaSpoilers() || MakuSettings.shouldConcealMessage(c,acc,message)
                || MakuSettings.isFullyHiddenIncomingMessage(c,acc,message)
                || MakuSettings.hideOrdinaryHistoryMessage(c, acc, did < 0, message)) return false;
        if (message.messageOwner.entities != null) {
            for (TLRPC.MessageEntity e : message.messageOwner.entities)
                if (e instanceof TLRPC.TL_messageEntitySpoiler) return false;
        }
        return true;
    }

    /** Fit stored videos using their encoded dimensions. Thumbnail resolution is not source resolution. */
    public static float videoFit(Context context, int account, MessageObject message, float width, float height, float scale) {
        if (context == null || !MakuSettings.ordinaryViewerMedia(message) || message.currentAccount != account
                || message.type != MessageObject.TYPE_VIDEO || message.isLivePhoto() || message.isRoundVideo()
                || MakuSettings.alwaysZoomMediaToScreen(context,UserConfig.getInstance(account).getClientUserId())) return scale;
        TLRPC.Document doc = message.getDocument();
        if (doc == null || doc.attributes == null) return scale;
        for (TLRPC.DocumentAttribute a : doc.attributes) {
            if (a instanceof TLRPC.TL_documentAttributeVideo && a.w > 0 && a.h > 0)
                return MediaFitPolicy.cap(scale,width,height,a.w,a.h);
        }
        return scale;
    }

    public static void show(BaseFragment parent, int account) {
        if (parent.getParentActivity() == null || account != parent.getCurrentAccount()) return;
        LiveWallpaper editor = new LiveWallpaper(parent);
        if (editor.current()) editor.menu();
    }

    private String key(long id) { return WallpaperCache.PREFIX + id; }

    public static boolean enabled(int account) {
        return Port120.flag(account,"liveWallpapersEnabled",true);
    }

    private boolean keepPlaying() {
        return Port120.flag(account,"liveWallpapersKeepPlayingMinimized",false);
    }

    private void updateFlag(String key,boolean on) {
        if(!current())return;
        preferences.edit().putBoolean(key,on).apply();
        if(parent instanceof ChatActivity)attach((ChatActivity)parent);
        menu();
    }

    private void manageCache() {
        final java.util.Map<String,?> before=preferences.getAll();
        IO.execute(()->{
            try {
                WallpaperCache c=WallpaperCache.scan(directory(),before);
                MAIN.post(()->{
                    if(!current() || parent.isPaused())return;
                    String total=android.text.format.Formatter.formatFileSize(host,c.used+c.unused);
                    String free=android.text.format.Formatter.formatFileSize(host,c.unused);
                    AlertDialog.Builder b=new AlertDialog.Builder(host)
                        .setTitle(tr("Кэш живых обоев","Wallpaper cache"))
                        .setMessage(tr("Всего ","Total ")+total+tr(". Не используется ",". Unused ")+free)
                        .setNegativeButton(android.R.string.cancel,null);
                    if(c.unused>0)b.setNeutralButton(tr("Удалить лишнее","Remove unused"),(d,i)->clearCache(c,false,before));
                    if(c.used>0)b.setPositiveButton(tr("Сбросить все…","Reset all…"),(d,i)->MAIN.post(()->{
                        if(current() && !parent.isPaused()) parent.showDialog(new AlertDialog.Builder(host)
                            .setTitle(tr("Сбросить обои во всех чатах аккаунта?","Reset wallpapers in all chats on this account?"))
                            .setMessage(tr("Локальные копии и кадрирование будут удалены. Для восстановления выберите исходные файлы заново.",
                                    "Local copies and crops will be removed. Choose the source files again to restore them."))
                            .setNegativeButton(android.R.string.cancel,null)
                            .setPositiveButton(tr("Сбросить","Reset"),(v,k)->clearCache(c,true,before)).create());
                    }));
                    parent.showDialog(b.create());
                });
            }catch(IOException e){MAIN.post(this::error);}
        });
    }

    private void clearCache(WallpaperCache c,boolean all,java.util.Map<String,?> before) {
        if(!current() || parent.isPaused())return;
        if(all) {
            java.util.Map<String,?> now=preferences.getAll();
            SharedPreferences.Editor edit=preferences.edit();
            for(String key:before.keySet()) if(key.startsWith(WallpaperCache.PREFIX)
                    && java.util.Objects.equals(before.get(key),now.get(key)))edit.remove(key);
            edit.apply();
            if(parent instanceof ChatActivity)attach((ChatActivity)parent);
        }
        IO.execute(()->{
            int failed=c.remove(all,preferences.getAll());
            MAIN.post(()->{
                if(current())toast(host,failed==0?tr("Кэш очищен","Cache cleared"):
                        tr("Часть файлов не удалена","Some files could not be removed"));
            });
        });
    }
    private File directory() { return new File(host.getFilesDir(), "maku-live-" + owner); }

    private String saved(long id) {
        try {
            String s = preferences.getString(key(id), null);
            return LiveCrop.parse(s) != null && file(s).isFile() ? s : null;
        } catch (ClassCastException bad) { return null; }
    }
    private File file(String s) { return new File(directory(),s.substring(0,s.indexOf('|'))); }
    private String active() {
        String s = saved(peer);
        return s != null ? s : saved(0);
    }

    private void menu() {
        ArrayList<CharSequence> labels = new ArrayList<>();
        ArrayList<Runnable> actions = new ArrayList<>();
        if(peer==0) {
            boolean on=enabled(account), play=keepPlaying();
            labels.add(tr("Живые обои","Live wallpapers")+(on?tr(" · вкл."," · on"):tr(" · выкл."," · off")));
            actions.add(()->updateFlag("liveWallpapersEnabled",!on));
            labels.add(tr("Продолжать при сворачивании","Keep playing when minimized")+(play?tr(" · вкл."," · on"):tr(" · выкл."," · off")));
            actions.add(()->updateFlag("liveWallpapersKeepPlayingMinimized",!play));
            labels.add(tr("Размер и очистка кэша","Storage and cache cleanup"));
            actions.add(this::manageCache);
        }
        labels.add(tr("Выбрать MP4 или GIF", "Pick MP4 or GIF"));
        actions.add(this::pick);
        if (parent instanceof ChatActivity) {
            labels.add(tr("Видео и GIF из чата", "Chat videos and GIFs"));
            actions.add(() -> library(false));
        }
        labels.add(tr("Сохранённые GIF Telegram", "Saved Telegram GIFs"));
        actions.add(() -> library(true));
        String raw = active();
        if (raw != null) {
            labels.add(tr("Изменить кадр и яркость", "Adjust crop and brightness"));
            actions.add(() -> {
                if (peer != 0 && saved(peer) == null)
                    load(() -> new FileInputStream(file(raw)), () -> raw.equals(active()),
                            "/makugram_wallpaper " + raw.substring(raw.indexOf('|')+1));
                else edit(file(raw), LiveCrop.parse(raw), false, () -> raw.equals(active()));
            });
            labels.add(tr("Поделиться обоями", "Share wallpaper"));
            actions.add(() -> confirmShare(raw));
        }
        if (saved(peer) != null) {
            labels.add(peer == 0 ? tr("Убрать общие обои", "Remove default wallpaper")
                    : tr("Вернуть общие обои", "Use default wallpaper"));
            actions.add(() -> save(null));
        }
        parent.showDialog(new AlertDialog.Builder(host)
                .setTitle(peer == 0 ? tr("Обои для всех чатов", "Default wallpaper")
                        : tr("Обои этого чата", "This chat’s wallpaper"))
                .setItems(labels.toArray(new CharSequence[0]), (d,i) -> {
                    if (current()) MAIN.post(() -> { if (current()) actions.get(i).run(); });
                }).setNegativeButton(android.R.string.cancel,null).create());
    }

    private void save(String value) {
        if (!current()) return;
        String old = saved(peer);
        SharedPreferences.Editor edit=preferences.edit().putString(key(peer), value);
        if(value!=null)edit.putBoolean("liveWallpapersEnabled",true);
        edit.apply();
        if (parent instanceof ChatActivity) attach((ChatActivity)parent);
        if (old != null && (value == null || !file(old).equals(file(value)))) {
            File previous = file(old);
            IO.execute(() -> previous.delete());
        }
        toast(host,tr("Обои обновлены","Wallpaper updated"));
    }

    public static void detach(ChatActivity chat) {
        SizeNotifierFrameLayout root = chat.getContentView();
        if (root == null) return;
        for (int i = root.getChildCount()-1; i >= 0; i--) {
            if (root.getChildAt(i) instanceof LiveBackdrop) root.removeViewAt(i);
        }
    }

    public static void pause(ChatActivity chat) {
        int account=chat.getCurrentAccount();
        if (ApplicationLoader.mainInterfacePaused && UserConfig.selectedAccount==account
                && chat.isLastFragment() && enabled(account)
                && Port120.flag(account,"liveWallpapersKeepPlayingMinimized",false)
                && !MakuDialogs.isSecret(account,chat.getDialogId())
                && !MakuSettings.streamerForAccount(ApplicationLoader.applicationContext,account)) return;
        detach(chat);
    }

    public static void attach(ChatActivity chat) {
        SizeNotifierFrameLayout root = chat.getContentView();
        if (root == null || chat.getParentActivity() == null || chat.isSecretChat()
                || !enabled(chat.getCurrentAccount())) {detach(chat);return;}
        LiveWallpaper editor = new LiveWallpaper(chat);
        if (!editor.current() || editor.peer == 0 || MakuSettings.streamerForAccount(editor.host,editor.account)) {
            detach(chat);
            return;
        }
        String saved = editor.active();
        if (saved == null) {detach(chat);return;}
        for (int i=0;i<root.getChildCount();i++) {
            if (!(root.getChildAt(i) instanceof LiveBackdrop)) continue;
            LiveBackdrop current=(LiveBackdrop)root.getChildAt(i);
            if(current.matches(editor.file(saved),saved)){
                current.keepPlayback(editor.keepPlaying());
                return;
            }
        }
        detach(chat);
        LiveBackdrop view = new LiveBackdrop(editor.host, editor.file(saved), LiveCrop.parse(saved), null);
        view.keepPlayback(editor.keepPlaying());
        int index = root.backgroundView == null ? 0 : root.indexOfChild(root.backgroundView) + 1;
        root.addView(view,index,new FrameLayout.LayoutParams(-1,-1));
    }

    private void pick() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
                .addCategory(Intent.CATEGORY_OPENABLE)
                .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"video/mp4","image/gif"});
        requests.put(parent, owner);
        try { parent.startActivityForResult(intent, PICK); }
        catch (RuntimeException e) { requests.remove(parent); error(); }
    }

    public static boolean result(BaseFragment parent, int request, int code, Intent data) {
        if (request != PICK) return QuoteCreator.result(parent,request,code,data);
        Long owner = requests.remove(parent);
        if (code != Activity.RESULT_OK || owner == null || data == null || data.getData() == null
                || parent.getParentActivity() == null) return true;
        Uri uri = data.getData();
        LiveWallpaper editor = new LiveWallpaper(parent);
        if (!"content".equals(uri.getScheme()) || !editor.current() || owner.longValue() != editor.owner) return true;
        editor.host.getWindow().getDecorView().post(() -> {
            if (editor.current()) editor.load(() -> editor.host.getContentResolver().openInputStream(uri), () -> true, null);
        });
        return true;
    }

    private void library(boolean gifs) {
        if (MakuSettings.streamerForAccount(host,account)) { error(); return; }
        ArrayList<CharSequence> labels = new ArrayList<>();
        ArrayList<Runnable> actions = new ArrayList<>();
        ArrayList<TLRPC.Document> documents = new ArrayList<>();
        ArrayList<Object> sources = new ArrayList<>();
        if (gifs) {
            MediaDataController m = MediaDataController.getInstance(account);
            m.loadRecents(0,true,true,false);
            for (TLRPC.Document doc : m.getRecentGifs()) {
                if (doc == null || doc.size > MAX) continue;
                documents.add(doc);
                sources.add("gif");
                labels.add("GIF " + (labels.size()+1) + " · " + Math.max(1,doc.size/1024) + " KB");
                actions.add(() -> download(doc,"gif", () -> m.getRecentGifs().contains(doc), null));
            }
        } else {
            ChatActivity chat = (ChatActivity)parent;
            for (MessageObject message : chat.messages) {
                if (message == null || !(message.isVideo() || message.isGif()) || !readable(chat,message)) continue;
                TLRPC.Document doc = message.getDocument();
                if (doc == null || doc.size > MAX) continue;
                documents.add(doc);
                sources.add(message);
                String name = FileLoader.getDocumentFileName(doc);
                labels.add((message.isGif() ? "GIF" : tr("Видео","Video")) + " · " +
                        java.text.DateFormat.getDateTimeInstance(3,3).format(new java.util.Date(message.messageOwner.date * 1000L))
                        + (name == null || name.isEmpty() ? "" : "\n"+name));
                actions.add(() -> download(doc,message, () -> chat.messages.contains(message)
                        && message.getDocument() == doc && readable(chat,message), message.messageOwner.message));
            }
        }
        if (labels.isEmpty()) {
            toast(host, gifs ? tr("Откройте GIF в клавиатуре Telegram и повторите выбор", "Open Telegram GIFs first, then retry")
                    : tr("Среди загруженных сообщений нет доступных видео или GIF","No eligible videos or GIFs in loaded messages"));
            return;
        }
        BaseAdapter adapter = new BaseAdapter() {
            @Override public int getCount() { return documents.size(); }
            @Override public Object getItem(int i) { return documents.get(i); }
            @Override public long getItemId(int i) { return documents.get(i).id; }
            @Override public View getView(int i, View convert, ViewGroup parent) {
                LinearLayout row = convert instanceof LinearLayout ? (LinearLayout)convert : null;
                if (row == null) {
                    row = new LinearLayout(host);
                    row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                    row.setPadding(AndroidUtilities.dp(16),AndroidUtilities.dp(6),AndroidUtilities.dp(16),AndroidUtilities.dp(6));
                    BackupImageView preview = new BackupImageView(host);
                    preview.setRoundRadius(AndroidUtilities.dp(8));
                    row.addView(preview,AndroidUtilities.dp(66),AndroidUtilities.dp(66));
                    TextView text = new TextView(host);
                    text.setPaddingRelative(AndroidUtilities.dp(12),0,0,0);
                    text.setMaxLines(3);
                    text.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    row.addView(text,new LinearLayout.LayoutParams(0,-2,1));
                }
                BackupImageView preview = (BackupImageView)row.getChildAt(0);
                TLRPC.Document doc = documents.get(i);
                TLRPC.PhotoSize thumb = doc.thumbs == null ? null : FileLoader.getClosestPhotoSizeWithSize(doc.thumbs,160);
                if (thumb == null) preview.setImageResource(android.R.drawable.ic_media_play);
                else preview.setImage(ImageLocation.getForDocument(thumb,doc),"66_66",
                        (android.graphics.drawable.Drawable)null,sources.get(i));
                ((TextView)row.getChildAt(1)).setText(labels.get(i));
                return row;
            }
        };
        parent.showDialog(new AlertDialog.Builder(host).setTitle(gifs ? "GIF" : tr("Медиа чата","Chat media"))
                .setAdapter(adapter,(d,i) -> MAIN.post(() -> {
                    if (current()) actions.get(i).run();
                })).setNegativeButton(android.R.string.cancel,null).create());
    }

    private void download(TLRPC.Document doc, Object source, BooleanSupplier valid, String caption) {
        if (!valid.getAsBoolean()) { error(); return; }
        FileLoader loader = FileLoader.getInstance(account);
        File f = source instanceof MessageObject ? loader.getPathToMessage(((MessageObject)source).messageOwner)
                : loader.getPathToAttach(doc);
        if (f.isFile()) { load(() -> new FileInputStream(f),valid,caption); return; }
        AlertDialog loading = busy();
        if (!loading.isShowing()) return;
        loader.loadFile(doc,source,FileLoader.PRIORITY_NORMAL,0);
        MAIN.postDelayed(new Runnable() {
            int polls;
            @Override public void run() {
                if (!loading.isShowing()) return;
                if (!current() || !valid.getAsBoolean() || ++polls > 240) {
                    loading.dismiss();
                    if (current()) error();
                } else if (f.isFile() && f.length() > 0) {
                    loading.dismiss();
                    load(() -> new FileInputStream(f),valid,caption);
                } else MAIN.postDelayed(this,500);
            }
        },500);
    }

    private AlertDialog busy() {
        AlertDialog d = new AlertDialog.Builder(host).setTitle(tr("Подготовка обоев","Preparing wallpaper"))
                .setView(new ProgressBar(host)).setNegativeButton(android.R.string.cancel,null).create();
        parent.showDialog(d);
        return d;
    }

    private interface Source { InputStream open() throws IOException; }

    private void load(Source source, BooleanSupplier valid, String caption) {
        AlertDialog progress = busy();
        if (!progress.isShowing()) return;
        AtomicBoolean stop = new AtomicBoolean();
        progress.setOnCancelListener(d -> stop.set(true));
        progress.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v -> {
            stop.set(true);
            progress.dismiss();
        });
        IO.execute(() -> {
            File tmp = null, result = null;
            try {
                File dir = directory();
                dir.mkdirs();
                tmp = File.createTempFile("import-", ".part", dir);
                try (InputStream in = source.open(); OutputStream out = new FileOutputStream(tmp)) {
                    transfer(in,out,stop);
                }
                String ext = inspect(tmp);
                File dst = new File(dir, UUID.randomUUID().toString()+ext);
                if (tmp.renameTo(dst)) result = dst;
            } catch (Exception ignored) {
            } finally { if (tmp != null) tmp.delete(); }
            File imported = result;
            MAIN.post(() -> {
                boolean allowed = current() && progress.isShowing() && !stop.get() && valid.getAsBoolean();
                progress.dismiss();
                if (!allowed) { if (imported != null) imported.delete(); return; }
                if (imported == null) { error(); return; }
                LiveCrop crop = null;
                if (caption != null && caption.startsWith("/makugram_wallpaper ")) {
                    crop = LiveCrop.parse(imported.getName()+"|"+caption.substring("/makugram_wallpaper ".length()).trim());
                }
                edit(imported, crop == null ? new LiveCrop(0,50,50,30) : crop, true, valid);
            });
        });
    }

    static void transfer(InputStream input, OutputStream output, AtomicBoolean stop) throws IOException {
        if (input == null || output == null) throw new IOException();
        byte[] buffer = new byte[65536];
        long total = 0;
        for (int n; (n = input.read(buffer)) != -1;) {
            if ((total += n) > MAX || (stop != null && stop.get())) throw new IOException();
            output.write(buffer,0,n);
        }
        if (total == 0) throw new IOException();
    }

    private String inspect(File file) throws IOException {
        byte[] b = new byte[12];
        try (DataInputStream s = new DataInputStream(new FileInputStream(file))) { s.readFully(b); }
        if (b[0]=='G' && b[1]=='I' && b[2]=='F' && b[3]=='8') {
            int width = (b[6] & 255) + (b[7] & 255)*256, height = (b[8] & 255) + (b[9] & 255)*256;
            if (Build.VERSION.SDK_INT < 28 || width < 1 || height < 1 || width > 4096 || height > 4096)
                throw new IOException();
            return ".gif";
        }
        if (b[4]!='f' || b[5]!='t' || b[6]!='y' || b[7]!='p') throw new IOException();
        MediaMetadataRetriever m = new MediaMetadataRetriever();
        try {
            m.setDataSource(file.getAbsolutePath());
            int duration = Integer.parseInt(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
            int w = Integer.parseInt(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
            int h = Integer.parseInt(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
            if (w <= 0 || h <= 0 || w > 4096 || h > 4096 || duration <= 0 || duration > 120000) throw new IOException();
        } finally { m.release(); }
        return ".mp4";
    }

    private void error() {
        toast(host,tr("Не удалось открыть обои. MP4 до 2 мин или GIF с Android 9, до 300 МБ",
                "Cannot open wallpaper. MP4 up to 2 min or GIF on Android 9+, up to 300 MB"));
    }

    private void edit(File file, LiveCrop crop, boolean imported, BooleanSupplier valid) {
        if (!current() || !valid.getAsBoolean()) { if (imported) file.delete(); return; }
        LinearLayout layout = new LinearLayout(host);
        layout.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(host);
        scroll.addView(layout);
        LiveBackdrop backdrop = new LiveBackdrop(host,file,crop,this::error);
        int height = Math.min(host.getResources().getDisplayMetrics().heightPixels / 3, AndroidUtilities.dp(320));
        int width = Math.max(1,Math.round(height * host.getResources().getDisplayMetrics().widthPixels /
                (float)host.getResources().getDisplayMetrics().heightPixels));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(width,height);
        params.gravity = android.view.Gravity.CENTER_HORIZONTAL;
        layout.addView(backdrop,params);
        String[] names = {tr("Масштаб","Zoom"),tr("По горизонтали","Horizontal"),tr("По вертикали","Vertical"),tr("Затемнение","Dimming")};
        int[] values = {crop.zoom,crop.x,crop.y,crop.dim};
        for (int i=0; i<4; i++) {
            int index=i;
            TextView label=new TextView(host);
            label.setPadding(AndroidUtilities.dp(16),0,0,0);
            layout.addView(label);
            SeekBar seek=new SeekBar(host);
            seek.setContentDescription(names[i]);
            seek.setMax(i==3 ? 75 : 100);
            seek.setProgress(values[i]);
            label.setText(names[i]+" · "+values[i]);
            seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                public void onStartTrackingTouch(SeekBar s) {}
                public void onStopTrackingTouch(SeekBar s) {}
                public void onProgressChanged(SeekBar s,int v,boolean user) {
                    if (index==0) crop.zoom=v;
                    if (index==1) crop.x=v;
                    if (index==2) crop.y=v;
                    if (index==3) crop.dim=v;
                    label.setText(names[index]+" · "+v);
                    backdrop.transform();
                }
            });
            layout.addView(seek,-1,AndroidUtilities.dp(42));
        }
        AtomicBoolean keep = new AtomicBoolean(!imported);
        AlertDialog dialog = new AlertDialog.Builder(host).setTitle(tr("Кадр и яркость","Crop and brightness"))
                .setView(scroll).setPositiveButton(tr("Применить","Apply"),null)
                .setNegativeButton(android.R.string.cancel,null).create();
        parent.showDialog(dialog, d -> { if (!keep.get()) file.delete(); });
        if (!dialog.isShowing()) { if (imported) file.delete(); return; }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (!backdrop.ready || !current() || !valid.getAsBoolean()) { error(); return; }
            keep.set(true);
            dialog.dismiss();
            save(crop.encode(file.getName()));
        });
    }

    static File outgoing(Context c,String suffix) {
        File dir = new File(c.getFilesDir(),"cache/maku-outgoing");
        dir.mkdirs();
        File[] files = dir.listFiles();
        if (files != null) for (File old : files)
            if (old.lastModified() < System.currentTimeMillis()-86400000L) old.delete();
        return new File(dir,"MakuGram-"+UUID.randomUUID()+suffix);
    }

    static void share(Activity host, File file, String type, String caption) {
        try {
            Uri uri = FileProvider.getUriForFile(host,host.getPackageName()+".provider",file);
            Intent send = new Intent(Intent.ACTION_SEND).setType(type);
            send.putExtra(Intent.EXTRA_STREAM,uri);
            send.setClipData(ClipData.newRawUri("MakuGram",uri));
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            if (caption != null) send.putExtra(Intent.EXTRA_TEXT,caption);
            host.startActivity(Intent.createChooser(send,tr("Поделиться","Share")));
        } catch (RuntimeException e) { toast(host,tr("Не удалось поделиться","Sharing failed")); }
    }

    private void confirmShare(String raw) {
        parent.showDialog(new AlertDialog.Builder(host).setTitle(tr("Поделиться оригиналом?","Share the original?"))
                .setMessage(tr("Получатель увидит весь файл, включая звук и края за пределами кадра. Настройки кадра передаются в подписи.",
                        "The recipient gets the full source, including audio and areas outside your crop. Crop settings travel in the caption."))
                .setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(tr("Выбрать получателя","Choose recipient"),(d,w) -> {
                    if (!current() || !raw.equals(active())) return;
                    File source = file(raw);
                    boolean gif = source.getName().endsWith(".gif");
                    IO.execute(() -> {
                        File target = outgoing(host,gif ? ".gif" : ".mp4");
                        try (FileInputStream in = new FileInputStream(source); FileOutputStream out = new FileOutputStream(target)) {
                            transfer(in,out,null);
                        } catch (IOException e) { target.delete(); MAIN.post(this::error); return; }
                        MAIN.post(() -> {
                            if (!current() || parent.isPaused() || !raw.equals(active())) { target.delete(); return; }
                            share(host,target,gif ? "image/gif" : "video/mp4","/makugram_wallpaper "+raw.substring(raw.indexOf('|')+1));
                        });
                    });
                }).create());
    }
}
