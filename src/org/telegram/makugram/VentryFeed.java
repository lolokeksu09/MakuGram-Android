// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.makugram;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import java.text.DateFormat;
import java.util.*;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLMethod;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.BackupImageView;

/** Read-only, per-window snapshots. Only the user's channel choices survive dismissal. */
public final class VentryFeed implements NotificationCenter.NotificationCenterDelegate {
    private static final String SOURCES = "v30Work.feedChannels";
    private final BaseFragment host;
    private final Activity activity;
    private final int account;
    private final long owner;
    private final MessagesController mc;
    private final ConnectionsManager cm;
    private final SharedPreferences prefs;
    private final boolean gallery;
    private final int ink, muted, accent, surface;
    private final ArrayList<MessageObject> rows = new ArrayList<>();
    private final HashSet<String> seen = new HashSet<>();
    private final HashSet<String> stale = new HashSet<>();
    private final LinkedHashMap<Long,Integer> offsets = new LinkedHashMap<>();
    private final ArrayDeque<Long> pending = new ArrayDeque<>();
    private final DateFormat stamp = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT);
    private int requestId, generation, errors, kind, rate, offset, pages;
    private long offsetPeer, min, max, from, until;
    private boolean loading, ended, largest, closed;
    private AlertDialog window;
    private TextView status, more;
    private ListView list;
    private FeedAdapter adapter;

    public static boolean available(BaseFragment host) {
        if (host == null || host.getParentActivity() == null) return false;
        int a = host.getCurrentAccount();
        return a == UserConfig.selectedAccount && Port120.owner(a) > 0
                && !SharedConfig.appLocked && !SharedConfig.isWaitingForPasscodeEnter
                && !MakuSettings.streamerForAccount(host.getParentActivity(), a);
    }

    public static void open(BaseFragment host, boolean gallery) {
        if (available(host) && !host.isPaused()) new VentryFeed(host, gallery).start();
    }

    private VentryFeed(BaseFragment host, boolean gallery) {
        this.host = host;
        activity = host.getParentActivity();
        account = host.getCurrentAccount();
        owner = Port120.owner(account);
        prefs = MakuSettings.prefs(activity, owner);
        mc = MessagesController.getInstance(account);
        cm = ConnectionsManager.getInstance(account);
        this.gallery = gallery;
        ink = VentryStyle.text(account, Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        muted = VentryStyle.muted(account, Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        accent = VentryStyle.accent(account, Theme.isCurrentThemeDark());
        surface = VentryStyle.surface(account, Theme.getColor(Theme.key_windowBackgroundWhite));
    }

    private boolean valid() {
        return !closed && available(host) && host.getCurrentAccount() == account && !host.isPaused()
                && host.getParentActivity() == activity && !activity.isFinishing() && Port120.owner(account) == owner;
    }
    private boolean active() { return valid() && window != null && window.isShowing(); }
    private VentryChatActions.Visibility visibility() { return new VentryChatActions.Visibility(activity, account, owner); }
    private static String tr(String ru, String en) { return Port120.tr(ru, en); }
    private static int dp(int value) { return AndroidUtilities.dp(value); }
    private void later(Runnable action) { AndroidUtilities.runOnUIThread(() -> { if (valid()) action.run(); }); }
    private void toast(String message) { Toast.makeText(activity, message, Toast.LENGTH_SHORT).show(); }
    private Set<Long> selected() {
        try { return FeedPolicy.selected(prefs.getStringSet(SOURCES, Collections.emptySet())); }
        catch (ClassCastException invalid) { return Collections.emptySet(); }
    }

    private boolean unrestricted(ArrayList<TLGen_RestrictionReason> reasons) {
        return reasons != null && mc.getRestrictionReason(reasons) == null && !mc.isSensitive(reasons);
    }

    private boolean channel(long did, VentryChatActions.Visibility visible) {
        if (did >= 0 || !visible.visible(did)) return false;
        var chat = mc.getChat(-did);
        return chat != null && ChatObject.isChannelAndNotMegaGroup(chat) && !ChatObject.isNotInChat(chat)
                && !ChatObject.isMonoForum(chat) && !mc.isPeerNoForwards(did) && unrestricted(chat.restriction_reason);
    }

    private void start() {
        if (gallery) { filters(); return; }
        var visible = visibility();
        for (long id : selected()) if (channel(id, visible)) offsets.put(id, 0);
        if (offsets.isEmpty()) choose();
        else display();
    }

    private void choose() {
        if (!valid()) return;
        var visible = visibility();
        var ids = new ArrayList<Long>();
        var labels = new ArrayList<String>();
        var found = new HashSet<Long>();
        var picked = new LinkedHashSet<>(selected());
        // The News tab can own subscriptions missing from both the main list and archive.
        for (var row : mc.getAllDialogs()) {
            if (row == null || row instanceof TLGen_Dialog_dialogFolder || row.peer == null) continue;
            long did = DialogObject.getPeerDialogId(row.peer);
            if (!found.add(did) || !channel(did, visible)) continue;
            ids.add(did);
            labels.add(DialogObject.getName(account,did));
        }
        if (ids.isEmpty()) { toast(tr("Среди загруженных чатов нет доступных каналов", "No eligible channels in loaded chats")); return; }
        var unavailable = new HashSet<>(picked);
        unavailable.removeAll(new HashSet<>(ids));
        if (!unavailable.isEmpty()) labels.add(tr("Сохранить недоступные каналы", "Keep unavailable channels"));
        boolean[] checks = new boolean[labels.size()];
        if (!unavailable.isEmpty()) checks[ids.size()] = true;
        for (int i=0;i<ids.size();i++) checks[i]=picked.contains(ids.get(i));
        var dialog = new AlertDialog.Builder(activity).setTitle(tr("Каналы ленты · до 20", "Feed channels · up to 20"))
                .setMultiChoiceItems(labels.toArray(new String[0]),checks,(d,i,on) -> {
                    if (i == ids.size()) {
                        if (!on) picked.removeAll(unavailable);
                        else if (picked.size() + unavailable.size() <= FeedPolicy.SOURCES) picked.addAll(unavailable);
                        else {
                            ((AlertDialog)d).getListView().setItemChecked(i,false);
                            toast(tr("Можно выбрать до 20 каналов", "Select up to 20 channels"));
                        }
                    } else if (!on) picked.remove(ids.get(i));
                    else if (picked.size()<FeedPolicy.SOURCES) picked.add(ids.get(i));
                    else {
                        ((AlertDialog)d).getListView().setItemChecked(i,false);
                        toast(tr("Можно выбрать до 20 каналов", "Select up to 20 channels"));
                    }
                }).setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(tr("Сохранить","Save"),(d,i)-> {
                    if (!valid()) return;
                    var safe = visibility();
                    var saved = new HashSet<String>();
                    boolean hasSource = false;
                    for (long peer : picked) {
                        if (channel(peer,safe)) hasSource = true;
                        else if (!unavailable.contains(peer)) continue;
                        saved.add(Long.toString(peer));
                    }
                    prefs.edit().putStringSet(SOURCES,saved).apply();
                    if (hasSource) later(this::start);
                }).create();
        if (VentryChatActions.protectDialog(dialog,prefs)) host.showDialog(dialog);
    }

    private EditText number(String hint) {
        EditText v = new EditText(activity);
        v.setHint(hint);
        v.setSingleLine(true);
        v.setInputType(InputType.TYPE_CLASS_NUMBER);
        v.setFilters(new InputFilter[]{new InputFilter.LengthFilter(6)});
        v.setSaveEnabled(false);
        return v;
    }
    private long value(EditText v) {
        try { return Integer.parseInt(v.getText().toString()); }
        catch (NumberFormatException empty) { return 0; }
    }

    private void filters() {
        if (!valid()) return;
        LinearLayout form = column();
        form.setPadding(dp(20),dp(10),dp(20),0);
        Spinner types = new Spinner(activity);
        String[] names = {tr("Фото и видео","Photos and videos"),tr("Только фото","Photos"),tr("Только видео","Videos"),tr("Документы","Documents")};
        var choices = new ArrayAdapter<>(activity,android.R.layout.simple_spinner_item,names);
        choices.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        types.setAdapter(choices);
        types.setSelection(kind);
        form.addView(types,-1,dp(48));
        LinearLayout sizes = new LinearLayout(activity);
        EditText lo = number(tr("От, МБ","Min MB")), hi = number(tr("До, МБ","Max MB"));
        if (min>0) lo.setText(Long.toString(min));
        if (max>0) hi.setText(Long.toString(max));
        sizes.addView(lo,new LinearLayout.LayoutParams(0,-2,1));
        sizes.addView(hi,new LinearLayout.LayoutParams(0,-2,1));
        form.addView(sizes);
        Button date = new Button(activity);
        date.setAllCaps(false);
        String any = tr("Любая дата", "Any date");
        date.setText(from==0?any:DateFormat.getDateInstance().format(new Date(from*1000)));
        form.addView(date,-1,-2);
        date.setOnClickListener(v -> {
            if (!valid()) return;
            if (from!=0) { from=until=0; date.setText(any);return; }
            Calendar c=Calendar.getInstance();
            DatePickerDialog picker = new DatePickerDialog(activity,(p,y,m,d)->{
                if (!valid()) return;
                c.set(y,m,d);
                long[] day=DiscoveryPolicy.day(c);
                from=day[0]/1000;until=day[1]/1000;
                date.setText(DateFormat.getDateInstance().format(c.getTime())+tr(" · Сбросить"," · Clear"));
            },c.get(Calendar.YEAR),c.get(Calendar.MONTH),c.get(Calendar.DAY_OF_MONTH));
            picker.getDatePicker().setMaxDate(System.currentTimeMillis());
            picker.getDatePicker().setMinDate(1356998400000L);
            picker.show();
        });
        CheckBox sort = new CheckBox(activity);
        sort.setText(tr("Сначала крупные файлы","Largest files first"));
        sort.setChecked(largest);
        form.addView(sort);
        var dialog = new AlertDialog.Builder(activity).setTitle(tr("Медиагалерея","Media gallery"))
                .setView(form).setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(tr("Найти","Search"),null).create();
        if (!VentryChatActions.protectDialog(dialog,prefs) || host.showDialog(dialog)==null) return;
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if (!valid()) return;
            min=value(lo); max=value(hi);
            if (max>0 && max<min) { hi.setError(tr("Меньше минимума","Below minimum"));return; }
            largest=sort.isChecked();
            kind=types.getSelectedItemPosition();
            dialog.dismiss();
            later(this::display);
        });
    }

    private LinearLayout column() {
        LinearLayout col = new LinearLayout(activity);
        col.setOrientation(LinearLayout.VERTICAL);
        return col;
    }
    private TextView text(int size, int color, boolean bold) {
        TextView t = new TextView(activity);
        t.setTextSize(size); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }
    private TextView command(LinearLayout layout, String name, Runnable action) {
        TextView b = text(14,accent,true);
        b.setText(name); b.setGravity(Gravity.CENTER); b.setMinHeight(dp(48));
        b.setBackgroundResource(android.R.drawable.list_selector_background);
        b.setOnClickListener(v -> { if (active()) action.run(); });
        b.setFocusable(true);
        layout.addView(b,new LinearLayout.LayoutParams(0,-2,1));
        return b;
    }
    private void display() {
        if (!valid()) return;
        LinearLayout panel = column();
        panel.setBackgroundColor(surface);
        int gutter=dp(16);
        TextView title=text(21,ink,true);
        title.setText(gallery?tr("Медиагалерея","Media gallery"):tr("Лента каналов","Channel feed"));
        title.setPadding(gutter,gutter,gutter,dp(2));
        panel.addView(title);
        status=text(13,muted,false);
        status.setPadding(gutter,0,gutter,dp(12));
        panel.addView(status);
        list=new ListView(activity);
        list.setSaveEnabled(false);
        list.setDivider(null);
        list.setDividerHeight(dp(7));
        list.setPadding(dp(8),0,dp(8),dp(4));
        adapter=new FeedAdapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent,v,i,id) -> { if (i>=0 && i<rows.size()) go(rows.get(i)); });
        panel.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout actions=new LinearLayout(activity);
        command(actions,gallery?tr("Фильтры","Filters"):tr("Каналы","Channels"),()->{
            VentryFeed next=new VentryFeed(host,gallery);
            next.kind=kind;next.min=min;next.max=max;next.from=from;next.until=until;next.largest=largest;
            window.dismiss();next.later(gallery?next::filters:next::choose);
        });
        command(actions,tr("Обновить","Refresh"),()->load(true));
        more=command(actions,tr("Ещё","More"),()->load(false));
        panel.addView(actions);
        window=new AlertDialog.Builder(activity).setView(panel)
                .setNegativeButton(tr("Закрыть","Close"),null).create();
        if (!VentryChatActions.protectDialog(window,prefs) || host.showDialog(window,d -> close())==null) return;
        int height=activity.getResources().getDisplayMetrics().heightPixels;
        window.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT,(int)(height*.87f));
        NotificationCenter.getGlobalInstance().addObserver(this,NotificationCenter.activeAccountChanged);
        for (int event:events) NotificationCenter.getInstance(account).addObserver(this,event);
        load(true);
    }

    private final int[] events = {NotificationCenter.messagesDeleted, NotificationCenter.replaceMessagesObjects, NotificationCenter.appDidLogout,
            NotificationCenter.historyCleared, NotificationCenter.removeAllMessagesFromDialog, NotificationCenter.updateInterfaces,
            NotificationCenter.userInfoDidLoad, NotificationCenter.chatInfoDidLoad};
    private void close() {
        if (closed) return;
        closed=true;
        generation++;
        if (requestId!=0) cm.cancelRequest(requestId,true);
        NotificationCenter.getGlobalInstance().removeObserver(this,NotificationCenter.activeAccountChanged);
        for (int event:events) NotificationCenter.getInstance(account).removeObserver(this,event);
        rows.clear(); pending.clear(); seen.clear(); stale.clear(); offsets.clear();
        if (list!=null) list.setAdapter(null);
    }
    @Override public void didReceivedNotification(int event,int a,Object... args) {
        if (closed) return;
        if (event==NotificationCenter.activeAccountChanged) {window.dismiss();return;}
        if (a!=account) return;
        if (!active() || event==NotificationCenter.appDidLogout) { window.dismiss();return; }
        if (event==NotificationCenter.historyCleared || event==NotificationCenter.removeAllMessagesFromDialog) {
            if (args.length==0 || !(args[0] instanceof Long id) || gallery || offsets.containsKey(id)) window.dismiss();
            return;
        }
        if (event==NotificationCenter.userInfoDidLoad || event==NotificationCenter.chatInfoDidLoad) {
            recheck();
            return;
        }
        if (event==NotificationCenter.updateInterfaces) {
            if (args.length>0 && args[0] instanceof Integer mask && (mask & ~MessagesController.UPDATE_MASK_USER_PRINT)==0) return;
            if (!rightsPending) {
                rightsPending=true;
                AndroidUtilities.runOnUIThread(this::recheck,180);
            }
            return;
        }
        if (event==NotificationCenter.messagesDeleted && args.length>=2 && args[0] instanceof List<?> ids && args[1] instanceof Number channel) {
            if (args.length>=3 && Boolean.TRUE.equals(args[2])) return;
            for (Object id:ids) stale.add(-Math.abs(channel.longValue())+":"+id);
        } else if (event==NotificationCenter.replaceMessagesObjects && args.length>=2 && args[0] instanceof Long did && args[1] instanceof List<?> edited) {
            for (Object m:edited) if (m instanceof MessageObject message) stale.add(did+":"+message.getId());
        }
        if (stale.size()>2048) { window.dismiss();return; }
        if (rows.removeIf(this::changed)) render();
    }

    private boolean rightsPending;
    private void recheck() {
        rightsPending=false;
        if (!active()) return;
        var visible=visibility();
        var checked=new HashSet<Long>();
        for (MessageObject message:rows) {
            if (checked.add(message.getDialogId()) && !permitted(message.messageOwner,visible)) {
                window.dismiss();
                return;
            }
        }
    }
    private boolean changed(MessageObject message) {
        long id=message.getDialogId();
        return stale.contains(id+":"+message.getId()) || (message.getChannelId()==0 && stale.contains("0:"+message.getId()));
    }

    private void load(boolean reset) {
        if (!active() || loading) return;
        if (reset) {
            pages=offset=rate=0;offsetPeer=0;ended=false;
            offsets.replaceAll((id,old)->0);
            seen.clear();stale.clear();rows.clear();adapter.notifyDataSetChanged();
        }
        pending.clear();errors=0;
        if (!gallery) for (var e:offsets.entrySet()) if (e.getValue()>=0) pending.add(e.getKey());
        if (rows.size()>=FeedPolicy.LIMIT || (gallery?ended:pending.isEmpty())) return;
        generation++; loading=true;more.setEnabled(false);more.setAlpha(.45f);
        next();
    }
    private void next() {
        if (!active()) return;
        if (rows.size()>=FeedPolicy.LIMIT || (!gallery && pending.isEmpty())) {finish();return;}
        status.setText(gallery?tr("Поиск по сообщениям…","Searching messages…"):
                tr("Каналы · ","Channels · ")+(offsets.size()-pending.size()+1)+" / "+offsets.size());
        TLMethod<?> request;
        long source = gallery ? 0 : pending.removeFirst();
        if (gallery) {
            TLMethod_messages_searchGlobal q = new TLMethod_messages_searchGlobal();
            q.q="";
            q.filter=switch (kind) {
                case 1 -> new TLGen_MessagesFilter_inputMessagesFilterPhotos();
                case 2 -> new TLGen_MessagesFilter_inputMessagesFilterVideo();
                case 3 -> new TLGen_MessagesFilter_inputMessagesFilterDocument();
                default -> new TLGen_MessagesFilter_inputMessagesFilterPhotoVideo();
            };
            q.min_date=(int)Math.max(0,from-1);
            q.max_date=until==0?0:(int)Math.min(Integer.MAX_VALUE,until+1);
            q.limit=80;q.offset_id=offset;q.offset_rate=rate;
            q.offset_peer=offsetPeer==0?new TLGen_InputPeer_inputPeerEmpty():mc.getInputPeer(offsetPeer);
            if (q.offset_peer==null) {ended=true;errors++;finish();return;}
            request=q;
        } else {
            var peer=mc.getInputPeer(source);
            if (peer==null || peer instanceof TLGen_InputPeer_inputPeerEmpty || !channel(source,visibility())) {
                offsets.put(source,-1);errors++;later(this::next);return;
            }
            TLMethod_messages_getHistory q=new TLMethod_messages_getHistory();
            q.peer=peer;q.offset_id=offsets.get(source);q.limit=FeedPolicy.POSTS;
            request=q;
        }
        int token=generation;
        requestId=cm.sendRequest(request,(response,error)->AndroidUtilities.runOnUIThread(()->{
            if (token!=generation || !active()) return;
            requestId=0;
            if (error!=null || !(response instanceof TLGen_messages_Messages page) || page instanceof TLGen_messages_Messages_messagesNotModified) {
                errors++;
                if (gallery || error==null || error.code==420 || error.code==429 || error.code<0) {finish();return;}
                later(this::next);return;
            }
            mc.putUsers(page.users,false);
            mc.putChats(page.chats,false);
            var visible=visibility();
            long lastDid=0;
            int last=0;
            for (TLRPC.Message item:page.messages) {
                if (item==null || item.id<=0 || item.peer_id==null || item instanceof TLRPC.TL_messageEmpty) continue;
                long did=MessageObject.getDialogId(item);
                if (did==0 || !gallery && did!=source) continue;
                last=item.id;lastDid=did;
                if (rows.size()>=FeedPolicy.LIMIT || !permitted(item,visible)) continue;
                MessageObject message=new MessageObject(account,item,false,false);
                if (!safe(message,visible) || !FeedPolicy.accepts(size(message),min,max,item.date,from,until)) continue;
                if (seen.add(did+":"+item.id)) rows.add(message);
            }
            boolean done=last==0 || page instanceof TLGen_messages_Messages_messages;
            if (gallery) {
                ended=done || (offset==last && offsetPeer==lastDid && rate==page.next_rate) || ++pages>=30;
                offset=last;offsetPeer=lastDid;rate=page.next_rate;
            } else offsets.put(source,done || offsets.get(source)==last?-1:last);
            render();
            if (gallery) finish(); else AndroidUtilities.runOnUIThread(this::next,150);
        }));
    }

    private boolean permitted(TLRPC.Message m, VentryChatActions.Visibility visible) {
        long did=MessageObject.getDialogId(m);
        if (!visible.visible(did) || mc.isPeerNoForwards(did) || m.noforwards || m.ttl_period!=0 || m.ttl!=0
                || m.destroyTime!=0 || m.destroyTimeMillis!=0 || m.rich_message!=null || m.action!=null
                || m.media instanceof TLRPC.TL_messageMediaPaidMedia
                || m.media!=null && (m.media.spoiler || m.media.ttl_seconds!=0)) return false;
        if (m.entities!=null) for (var e:m.entities) if (e instanceof TLRPC.TL_messageEntitySpoiler) return false;
        if (!gallery) return channel(did,visible);
        if (did>0) {
            var user=mc.getUser(did);
            // Without the full profile Telegram cannot determine a private chat's no-forward flags.
            return user!=null && !user.deleted && (did==owner || mc.getUserFull(did)!=null)
                    && unrestricted(user.restriction_reason);
        }
        var chat=mc.getChat(-did);
        return chat!=null && !ChatObject.isNotInChat(chat) && !ChatObject.isMonoForum(chat)
                && unrestricted(chat.restriction_reason);
    }
    private boolean safe(MessageObject m, VentryChatActions.Visibility visible) {
        long sender=m.getFromChatId();
        return m.currentAccount==account && !m.deleted && !changed(m) && !m.isSecret() && !m.isSecretMedia()
                && !m.isPaid() && !m.isPaidSuggestedPostProtected() && !m.hasExtendedMedia() && !m.hasRevealedExtendedMedia()
                && !m.isEphemeral() && !m.isVoiceOnce() && !m.isRoundOnce() && !m.isHiddenSensitive()
                && !m.isRestrictedMessage && !m.isSponsored() && !m.isStory() && !m.hasMediaSpoilers()
                && (sender==0 || sender==owner || visible.visible(sender)) && visible.safeForward(m)
                && !MakuSettings.rejectSearch(activity,account,m) && !MakuSettings.shouldConcealMessage(activity,account,m)
                && !MakuSettings.isFullyHiddenIncomingMessage(activity,account,m)
                && !MakuSettings.hideReplyPreview(activity,account,m)
                && !MakuSettings.hideOrdinaryHistoryMessage(activity,account,m.getDialogId()<0,m)
                && !MakuSettings.rejectRow(activity,account,m,false);
    }
    private static long size(MessageObject m) {
        long size=m.getSize();
        TLRPC.Photo photo=m.getPhoto();
        if (size==0 && photo!=null && photo.sizes!=null) {
            for (var thumb:photo.sizes) if (thumb!=null) size=Math.max(size,thumb.size);
        }
        return size;
    }
    private void go(MessageObject message) {
        if (!active()) return;
        var visible=visibility();
        if (!permitted(message.messageOwner,visible) || !safe(message,visible)) {window.dismiss();return;}
        long did=message.getDialogId();
        Bundle args=new Bundle();
        args.putLong(did>0?"user_id":"chat_id",Math.abs(did));
        args.putInt("message_id",message.getId());
        window.dismiss();
        AndroidUtilities.runOnUIThread(()->{
            if (!available(host) || host.isPaused() || host.getCurrentAccount()!=account
                    || activity!=host.getParentActivity() || Port120.owner(account)!=owner) return;
            var current=visibility();
            if (!permitted(message.messageOwner,current) || !safe(message,current) || !mc.checkCanOpenChat(args,host)) return;
            ChatActivity destination=new ChatActivity(args);
            destination.setCurrentAccount(account);
            host.presentFragment(destination);
        });
    }

    private void render() {
        rows.sort((a,b)->{
            int bytes=largest?Long.compare(size(b),size(a)):0;
            return bytes!=0?bytes:FeedPolicy.order(a.messageOwner.date,a.getDialogId(),a.getId(),
                    b.messageOwner.date,b.getDialogId(),b.getId());
        });
        adapter.notifyDataSetChanged();
        if (!loading) summary();
    }
    private void finish() {
        loading=false;
        boolean hasNext=rows.size()<FeedPolicy.LIMIT && (gallery?!ended:Collections.max(offsets.values())>=0);
        more.setEnabled(hasNext);more.setAlpha(hasNext?1f:.38f);
        summary();
    }
    private void summary() {
        String label=rows.isEmpty()?tr("Нет доступных записей","No visible items"):
                (gallery?tr("Найдено · ","Matches · "):tr("Публикации · ","Posts · "))+rows.size();
        if (errors>0) label+=tr(" · Не всё загружено"," · Incomplete");
        else if (rows.size()>=FeedPolicy.LIMIT || pages>=30) label+=tr(" · Лимит просмотра"," · Viewing limit");
        else if (rows.isEmpty() && more.isEnabled()) label+=tr(" · Нажмите «Ещё»"," · Tap More");
        status.setText(label);
    }

    private final class Cell extends LinearLayout {
        final BackupImageView preview;
        final TextView byline, caption, info;
        Cell() {
            super(activity);
            setOrientation(HORIZONTAL);setGravity(Gravity.CENTER_VERTICAL);
            setPadding(dp(13),dp(12),dp(13),dp(12));
            GradientDrawable card=new GradientDrawable();
            card.setColor(VentryStyle.backdrop(account,Theme.getColor(Theme.key_windowBackgroundGray)));
            card.setCornerRadius(dp(15));
            setBackground(card);
            preview=new BackupImageView(activity);
            preview.setRoundRadius(dp(10));
            LinearLayout.LayoutParams image=new LinearLayout.LayoutParams(dp(72),dp(72));
            image.setMarginEnd(dp(12));
            addView(preview,image);
            LinearLayout col=column();
            byline=text(14,accent,true);
            byline.setSingleLine(true);byline.setEllipsize(TextUtils.TruncateAt.END);
            caption=text(15,ink,false);
            caption.setMaxLines(gallery?2:6);caption.setEllipsize(TextUtils.TruncateAt.END);
            caption.setPadding(0,dp(4),0,dp(6));
            info=text(12,muted,false);
            col.addView(byline);col.addView(caption);col.addView(info);
            addView(col,new LinearLayout.LayoutParams(0,-2,1));
        }
        void bind(MessageObject message) {
            TLRPC.Document doc=message.getDocument();
            TLRPC.Photo photo=message.getPhoto();
            TLRPC.PhotoSize thumb=photo==null || photo.sizes==null?null:FileLoader.getClosestPhotoSizeWithSize(photo.sizes,160);
            ImageLocation location=thumb==null?null:ImageLocation.getForPhoto(thumb,photo);
            if (location==null && doc!=null && doc.thumbs!=null) {
                thumb=FileLoader.getClosestPhotoSizeWithSize(doc.thumbs,160);
                if (thumb!=null) location=ImageLocation.getForDocument(thumb,doc);
            }
            preview.setVisibility(location==null?GONE:VISIBLE);
            if (location==null) preview.setImageDrawable(null);
            else preview.setImage(location,"72_72",(Drawable)null,message);
            byline.setText(DialogObject.getName(account,message.getDialogId()));
            String text=message.messageOwner.message;
            if (TextUtils.isEmpty(text) && doc!=null) text=FileLoader.getDocumentFileName(doc);
            if (TextUtils.isEmpty(text)) text=message.messageText==null?null:message.messageText.toString();
            caption.setText(TextUtils.isEmpty(text)?tr("Открыть публикацию","Open message"):text.trim());
            long bytes=size(message);
            info.setText(stamp.format(new Date(message.messageOwner.date*1000L))+
                    (bytes>0?"   ·   "+AndroidUtilities.formatFileSize(bytes):""));
        }
    }

    private final class FeedAdapter extends BaseAdapter {
        public int getCount() {return rows.size();}
        public MessageObject getItem(int i) {return rows.get(i);}
        public long getItemId(int i) {return i;}
        public View getView(int i,View recycled,ViewGroup parent) {
            Cell row=recycled instanceof Cell item?item:new Cell();
            row.bind(getItem(i));
            return row;
        }
    }
}
