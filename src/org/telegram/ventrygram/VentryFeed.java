// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.ventrygram;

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

/** Read-only, per-window snapshots. Only feed names and channel choices survive dismissal. */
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
    private final FeedGroups groups;
    private final int ink, muted, accent, surface;
    private final ArrayList<MessageObject> rows = new ArrayList<>();
    private final IdentityHashMap<MessageObject, RowInfo> metadata = new IdentityHashMap<>();
    private long nextRowId;
    private static final class RowInfo {
        final long id, bytes;
        String details;
        RowInfo(long id, long bytes) { this.id = id; this.bytes = bytes; }
    }
    private final HashSet<String> seen = new HashSet<>();
    private final HashSet<String> stale = new HashSet<>(); // deletion tombstones only
    // Reconcile edits arriving between the request and a page's last UI frame.
    private final HashMap<String, MessageObject> pageEdits = new HashMap<>();
    private long loadingPeer;
    private final LinkedHashMap<Long,Integer> offsets = new LinkedHashMap<>();
    private final ArrayDeque<Long> pending = new ArrayDeque<>();
    private final DateFormat stamp = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT);
    private int requestId, generation, errors, kind, rate, offset, pages;
    private long offsetPeer, min, max, from, until;
    private boolean loading, ended, largest, closed, scrolling;
    private PageTask processing;
    private AlertDialog window;
    private TextView status, more;
    private ListView list;
    private FeedAdapter adapter;

    public static boolean available(BaseFragment host) {
        if (host == null || host.getParentActivity() == null) return false;
        int a = host.getCurrentAccount();
        return a == UserConfig.selectedAccount && Port120.owner(a) > 0
                && !SharedConfig.appLocked && !SharedConfig.isWaitingForPasscodeEnter
                && !VentrySettings.streamerForAccount(host.getParentActivity(), a);
    }

    public static void open(BaseFragment host, boolean gallery) {
        if (available(host) && !host.isPaused()) new VentryFeed(host, gallery).start();
    }

    private VentryFeed(BaseFragment host, boolean gallery) {
        this.host = host;
        activity = host.getParentActivity();
        account = host.getCurrentAccount();
        owner = Port120.owner(account);
        prefs = VentrySettings.prefs(activity, owner);
        mc = MessagesController.getInstance(account);
        cm = ConnectionsManager.getInstance(account);
        this.gallery = gallery;
        groups = gallery ? null : new FeedGroups(prefs, SOURCES, tr("Основная", "Main"));
        ink = VentryStyle.text(account, Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        muted = VentryStyle.muted(account, Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        accent = VentryStyle.accent(account, Theme.isCurrentThemeDark());
        surface = VentryStyle.surface(account, Theme.getColor(Theme.key_windowBackgroundWhite));
    }

    private boolean valid() {
        return !closed && available(host) && host.getCurrentAccount() == account && !host.isPaused()
                && host.getParentActivity() == activity && !activity.isFinishing() && !activity.isDestroyed()
                && Port120.owner(account) == owner;
    }
    private boolean active() { return valid() && window != null && window.isShowing(); }
    private VentryChatActions.Visibility visibility() { return new VentryChatActions.Visibility(activity, account, owner); }
    private static String tr(String ru, String en) { return Port120.tr(ru, en); }
    private static int dp(int value) { return AndroidUtilities.dp(value); }
    private void later(Runnable action) { AndroidUtilities.runOnUIThread(() -> { if (valid()) action.run(); }); }
    private void toast(String message) { Toast.makeText(activity, message, Toast.LENGTH_SHORT).show(); }
    private Set<Long> selected() { return groups.channels(groups.active()); }

    private boolean show(AlertDialog dialog) {
        return valid() && VentryChatActions.protectDialog(dialog,prefs) && host.showDialog(dialog) != null;
    }

    private void changedElsewhere() {
        toast(tr("Список лент изменился. Откройте его заново.", "Feeds changed. Reopen the list."));
    }

    private void manage() {
        if (!valid()) return;
        int activeId = groups.active();
        var labels = new ArrayList<String>();
        var handlers = new ArrayList<Runnable>();
        for (int i = 0; i < FeedGroups.COUNT; i++) {
            int id = i;
            String name = groups.name(id);
            if (name == null) continue;
            labels.add(id == activeId ? "✓  " + name : name);
            handlers.add(() -> {
                if (groups.switchTo(id)) start();
                else changedElsewhere();
            });
        }
        int free = groups.free();
        if (free >= 0) {
            labels.add(tr("＋  Создать ленту", "＋  Create feed"));
            handlers.add(() -> nameGroup(free, true));
        }
        labels.add(tr("Переименовать текущую", "Rename current feed"));
        handlers.add(() -> nameGroup(activeId, false));
        if (activeId != 0) {
            labels.add(tr("Удалить текущую", "Delete current feed"));
            handlers.add(() -> confirmDelete(activeId));
        }
        show(new AlertDialog.Builder(activity)
                .setTitle(tr("Мои ленты", "My feeds"))
                .setItems(labels.toArray(new String[0]), (d,i) -> later(handlers.get(i)))
                .setNegativeButton(android.R.string.cancel,null).create());
    }

    private void nameGroup(int id, boolean create) {
        if (!valid()) return;
        EditText name = new EditText(activity);
        name.setSingleLine(true);
        name.setSaveEnabled(false);
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(FeedGroups.NAME_LENGTH)});
        name.setHint(tr("Название ленты", "Feed name"));
        if (!create) {
            name.setText(groups.name(id));
            name.selectAll();
        }
        LinearLayout form = column();
        form.setPadding(dp(20),dp(8),dp(20),0);
        form.addView(name,-1,-2);
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(create ? tr("Новая лента", "New feed") : tr("Переименовать ленту", "Rename feed"))
                .setView(form).setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(create ? tr("Выбрать каналы","Choose channels") : tr("Сохранить","Save"),null)
                .create();
        if (!show(dialog)) return;
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (!valid()) return;
            String label = name.getText().toString().trim();
            if (!groups.canName(id,label)) {
                name.setError(tr("Укажите уникальное название", "Enter a unique name"));
                return;
            }
            dialog.dismiss();
            if (create) later(() -> choose(id,label));
            else if (groups.rename(id,label)) later(this::start);
            else changedElsewhere();
        });
    }

    private void confirmDelete(int id) {
        show(new AlertDialog.Builder(activity)
                .setTitle(tr("Удалить ленту «", "Delete feed “") + groups.name(id) + tr("»?", "”?"))
                .setMessage(tr("Удалится только подборка на этом устройстве. Подписки и другие ленты сохранятся.",
                        "Only this collection on this device will be deleted. Subscriptions and other feeds will stay."))
                .setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(tr("Удалить","Delete"),(d,i) -> {
                    if (!valid()) return;
                    if (groups.delete(id)) later(this::start);
                    else changedElsewhere();
                }).create());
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
        offsets.clear();
        for (long id : selected()) if (channel(id, visible)) offsets.put(id, 0);
        if (offsets.isEmpty()) choose();
        else display();
    }

    private void choose() { choose(groups.active(),null); }

    private void choose(int group, String newName) {
        if (valid()) new Picker(group,newName).open();
    }

    private void collectChannels(List<Long> ids, List<String> labels) {
        var visible = visibility();
        var found = new HashSet<Long>();
        // The News tab can own subscriptions missing from both the main list and archive.
        for (var row : mc.getAllDialogs()) {
            if (row == null || row instanceof TLGen_Dialog_dialogFolder || !(row instanceof TLGen_Dialog_dialog)) continue;
            // MessagesStorage restores dialog.id without a peer. Network rows can have only the peer.
            long remote = DialogObject.getPeerDialogId(row.peer);
            if (row.id != 0 && remote != 0 && remote != row.id) continue;
            long did = row.id != 0 ? row.id : remote;
            if (!found.add(did) || !channel(did, visible)) continue;
            ids.add(did);
            labels.add(DialogObject.getName(account,did));
        }
    }

    /** Keep a draft by dialog ID while the shared controller populates the inbox and archive. */
    private final class Picker implements NotificationCenter.NotificationCenterDelegate {
        final int group;
        final String newName;
        final Set<Long> original, picked;
        final Set<Long> unavailable = new HashSet<>();
        final ArrayList<Long> ids = new ArrayList<>();
        final ArrayList<String> labels = new ArrayList<>();
        final Runnable refresh = this::refresh;
        final Runnable timeout = this::timeout;
        AlertDialog dialog;
        ArrayAdapter<String> choices;
        ListView channels;
        TextView hint;
        Button loadMore;
        boolean waiting, timedOut, disposed;

        Picker(int group, String newName) {
            this.group = group;
            this.newName = newName;
            original = groups.channels(group);
            picked = new LinkedHashSet<>(original);
        }

        void open() {
            var builder = new AlertDialog.Builder(activity);
            var context = builder.getContext();
            var header = new LinearLayout(context);
            header.setOrientation(LinearLayout.VERTICAL);
            header.setPadding(dp(20),dp(16),dp(20),dp(8));
            var title = new TextView(context);
            title.setText(newName == null ? groups.name(group) : newName);
            title.setTextSize(20);
            title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            title.setSingleLine(true);
            title.setEllipsize(TextUtils.TruncateAt.END);
            header.addView(title);
            hint = new TextView(context);
            hint.setTextSize(14);
            hint.setPadding(0,dp(6),0,0);
            hint.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            header.addView(hint);
            loadMore = new Button(context,null,android.R.attr.borderlessButtonStyle);
            loadMore.setAllCaps(false);
            loadMore.setMinHeight(dp(48));
            loadMore.setOnClickListener(v -> requestMore());
            header.addView(loadMore,-1,-2);
            choices = new ArrayAdapter<>(context,android.R.layout.simple_list_item_multiple_choice,labels);
            dialog = builder.setCustomTitle(header).setAdapter(choices,null)
                    .setNeutralButton(tr("Ленты","Feeds"),(d,i) -> later(VentryFeed.this::manage))
                    .setNegativeButton(android.R.string.cancel,null)
                    .setPositiveButton(tr("Сохранить","Save"),null).create();
            if (!VentryChatActions.protectDialog(dialog,prefs) || host.showDialog(dialog,d -> dispose()) == null) return;
            channels = dialog.getListView();
            channels.setChoiceMode(ListView.CHOICE_MODE_MULTIPLE);
            channels.setSaveEnabled(false);
            channels.setOnItemClickListener((parent,v,i,id) -> toggle(i));
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> save());
            NotificationCenter.getGlobalInstance().addObserver(this,NotificationCenter.activeAccountChanged);
            NotificationCenter.getInstance(account).addObserver(this,NotificationCenter.appDidLogout);
            NotificationCenter.getInstance(account).addObserver(this,NotificationCenter.dialogsNeedReload);
            refresh();
            if (ids.isEmpty() && canLoad()) requestMore();
        }

        boolean showing() {
            return !disposed && dialog.isShowing() && valid();
        }

        boolean canLoad() {
            for (int folder = 0; folder <= 1; folder++) {
                if (mc.isLoadingDialogs(folder) || !mc.isDialogsEndReached(folder) ||
                        !mc.isServerDialogsEndReached(folder)) return true;
            }
            return false;
        }

        void requestMore() {
            if (!showing() || waiting) return;
            waiting = true;
            timedOut = false;
            controls();
            AndroidUtilities.runOnUIThread(timeout,12_000);
            for (int folder = 0; folder <= 1; folder++) {
                if (mc.isLoadingDialogs(folder)) continue;
                boolean cache = !mc.isDialogsEndReached(folder);
                if (cache || !mc.isServerDialogsEndReached(folder)) mc.loadDialogs(folder,-1,100,cache);
            }
            // An exhausted cursor may synchronously complete without adding a dialog.
            scheduleRefresh();
        }

        void scheduleRefresh() {
            AndroidUtilities.cancelRunOnUIThread(refresh);
            AndroidUtilities.runOnUIThread(refresh,100);
        }

        void timeout() {
            if (!showing() || !waiting) return;
            waiting = false;
            timedOut = true;
            refresh();
        }

        void refresh() {
            if (!showing()) return;
            if (!mc.isLoadingDialogs(0) && !mc.isLoadingDialogs(1)) {
                waiting = timedOut = false;
                AndroidUtilities.cancelRunOnUIThread(timeout);
            }
            int first = channels.getFirstVisiblePosition();
            long anchor = first >= 0 && first < ids.size() ? ids.get(first) : 0;
            int top = channels.getChildCount() == 0 ? 0 : channels.getChildAt(0).getTop() - channels.getPaddingTop();
            ids.clear();
            labels.clear();
            collectChannels(ids,labels);
            unavailable.clear();
            unavailable.addAll(original);
            for (long id : ids) unavailable.remove(id);
            if (!unavailable.isEmpty()) labels.add(tr("Сохранить недоступные каналы","Keep unavailable channels"));
            picked.removeIf(id -> !original.contains(id) && !ids.contains(id));
            channels.clearChoices();
            choices.notifyDataSetChanged();
            for (int i = 0; i < ids.size(); i++) if (picked.contains(ids.get(i))) channels.setItemChecked(i,true);
            if (!unavailable.isEmpty()) channels.setItemChecked(ids.size(),picked.containsAll(unavailable));
            int position = ids.indexOf(anchor);
            if (position >= 0 && position != first) channels.setSelectionFromTop(position,top);
            controls();
        }

        void controls() {
            boolean more = canLoad();
            loadMore.setVisibility(more ? View.VISIBLE : View.GONE);
            loadMore.setEnabled(!waiting);
            loadMore.setText(waiting ? tr("Загрузка каналов…","Loading channels…") :
                    timedOut ? tr("Повторить","Retry") : tr("Загрузить ещё","Load more channels"));
            String state = tr("Выбрано каналов · ","Channels selected · ") + picked.size() + " / " + FeedPolicy.SOURCES;
            if (timedOut) state = tr("Список загружен не полностью. Проверьте подключение.",
                    "Could not finish loading. Check your connection.");
            else if (ids.isEmpty() && !waiting) state = more
                    ? tr("Проверены не все чаты. Нажмите «Загрузить ещё», чтобы продолжить поиск в чатах и архиве.",
                         "Tap “Load more channels” to check the remaining chats and archive.")
                    : tr("Нет доступных подписок. Скрытые каналы и каналы с защитой контента не показываются.",
                         "No eligible subscriptions. Hidden and content-protected channels are excluded.");
            hint.setText(state);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(newName != null
                    ? !Collections.disjoint(picked,ids) : !ids.isEmpty() || !picked.equals(original));
        }

        void toggle(int i) {
            if (!showing() || i < 0 || i >= labels.size()) return;
            Set<Long> change = i == ids.size() ? unavailable : Collections.singleton(ids.get(i));
            if (!channels.isItemChecked(i)) picked.removeAll(change);
            else {
                var next = new LinkedHashSet<>(picked);
                next.addAll(change);
                if (next.size() <= FeedPolicy.SOURCES) picked.addAll(change);
                else {
                    channels.setItemChecked(i,false);
                    toast(tr("Можно выбрать до 20 каналов","Select up to 20 channels"));
                }
            }
            controls();
        }

        void save() {
            if (!showing()) return;
            var safe = visibility();
            var saved = new HashSet<String>();
            boolean hasSource = false;
            for (long peer : picked) {
                if (channel(peer,safe)) hasSource = true;
                else if (!unavailable.contains(peer) && !original.contains(peer)) continue;
                saved.add(Long.toString(peer));
            }
            if (newName != null && !hasSource) {
                toast(tr("Выберите хотя бы один канал","Select at least one channel"));
                refresh();
                return;
            }
            dialog.dismiss();
            if (!groups.save(group,newName,saved)) { changedElsewhere(); return; }
            if (hasSource) later(VentryFeed.this::start);
            else later(VentryFeed.this::manage);
        }

        @Override public void didReceivedNotification(int event,int a,Object... args) {
            if (disposed) return;
            if (event == NotificationCenter.activeAccountChanged || event == NotificationCenter.appDidLogout || !showing()) {
                dialog.dismiss();
            } else if (a == account && event == NotificationCenter.dialogsNeedReload) {
                scheduleRefresh();
            }
        }

        void dispose() {
            if (disposed) return;
            disposed = true;
            // Loading belongs to MessagesController and may still be needed by the main list.
            AndroidUtilities.cancelRunOnUIThread(refresh);
            AndroidUtilities.cancelRunOnUIThread(timeout);
            NotificationCenter.getGlobalInstance().removeObserver(this,NotificationCenter.activeAccountChanged);
            NotificationCenter.getInstance(account).removeObserver(this,NotificationCenter.appDidLogout);
            NotificationCenter.getInstance(account).removeObserver(this,NotificationCenter.dialogsNeedReload);
        }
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
        title.setText(gallery ? tr("Медиагалерея","Media gallery") : groups.name(groups.active()));
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setPadding(gutter,gutter,gutter,dp(2));
        if (gallery) panel.addView(title);
        else {
            LinearLayout header = new LinearLayout(activity);
            header.setGravity(Gravity.CENTER_VERTICAL);
            header.setPadding(0,0,dp(4),0);
            header.addView(title,new LinearLayout.LayoutParams(0,-2,1));
            TextView switcher = command(header,tr("Ленты ▾","Feeds ▾"),() -> {
                VentryFeed next = new VentryFeed(host,false);
                window.dismiss();
                next.later(next::manage);
            });
            switcher.setPadding(dp(12),dp(10),dp(12),0);
            switcher.setContentDescription(tr("Управление лентами","Manage feeds"));
            switcher.setLayoutParams(new LinearLayout.LayoutParams(-2,-2));
            panel.addView(header,-1,-2);
        }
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
        list.setOnItemClickListener((parent,v,i,id) -> {
            if (i >= 0 && i < rows.size() && v instanceof Cell cell && cell.bound == rows.get(i)
                    && adapter.getItemId(i) == id) go(cell.bound);
        });
        list.setOnScrollListener(new AbsListView.OnScrollListener() {
            public void onScroll(AbsListView view, int first, int visible, int total) {}
            public void onScrollStateChanged(AbsListView view, int state) { scrolling = state != SCROLL_STATE_IDLE; }
        });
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
        if (processing != null) {
            list.removeCallbacks(processing);
            processing = null;
        }
        rows.clear(); metadata.clear(); pending.clear(); seen.clear(); stale.clear(); pageEdits.clear(); offsets.clear();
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
            if (!gallery && !offsets.containsKey(did)) return;
            var visible = visibility();
            HashMap<Integer,MessageObject> changes = new HashMap<>();
            for (Object value : edited) {
                if (!(value instanceof MessageObject m) || m.currentAccount != account || m.messageOwner == null
                        || m.getId() <= 0 || m.getDialogId() != did.longValue()) continue;
                MessageObject edit = coalesce(changes.get(m.getId()), m, visible);
                changes.put(m.getId(), edit);
                if (loading && (gallery || loadingPeer == did)) {
                    String key = did+":"+m.getId();
                    pageEdits.put(key, coalesce(pageEdits.get(key), edit, visible));
                    if (pageEdits.size() > 256) { window.dismiss(); return; }
                }
            }
            if (changes.isEmpty()) return;
            if (processing != null) replaceRows(processing.accepted, did, changes, visible);
            if (replaceRows(rows, did, changes, visible)) render();
            return;
        } else {
            return;
        }
        if (stale.size()>2048) { window.dismiss();return; }
        if (rows.removeIf(message -> {
            if (!changed(message)) return false;
            metadata.remove(message);
            return true;
        })) render();
    }

    // A thumbnail callback may arrive after an edit, before the original page has rendered.
    // Once a row has become unavailable, keep it excluded for this page.
    private MessageObject coalesce(MessageObject previous, MessageObject incoming,
                                   VentryChatActions.Visibility visible) {
        if (previous == null || !permitted(incoming.messageOwner,visible) || !safe(incoming,visible)) return incoming;
        if (previous.messageOwner.edit_date > incoming.messageOwner.edit_date
                || !permitted(previous.messageOwner,visible) || !safe(previous,visible)) return previous;
        return incoming;
    }

    private boolean replaceRows(ArrayList<MessageObject> list, long peer, Map<Integer, MessageObject> changes,
                                VentryChatActions.Visibility visible) {
        boolean updated = false;
        for (ListIterator<MessageObject> it = list.listIterator(); it.hasNext();) {
            MessageObject old = it.next();
            if (old.getDialogId() != peer) continue;
            MessageObject edit = changes.get(old.getId());
            if (edit == null) continue;
            // A delayed preview for an earlier revision must not roll back a later edit.
            if (edit.messageOwner.edit_date < old.messageOwner.edit_date
                    && permitted(old.messageOwner,visible) && safe(old,visible)
                    && permitted(edit.messageOwner,visible) && safe(edit,visible)) continue;
            RowInfo info = metadata.remove(old);
            MessageObject replacement = replacement(edit, visible, info.id);
            if (replacement == null) it.remove();
            else it.set(replacement);
            updated = true;
        }
        return updated;
    }

    private MessageObject replacement(MessageObject edit, VentryChatActions.Visibility visible, long rowId) {
        TLRPC.Message item = edit.messageOwner;
        if (item == null || item.peer_id == null || item instanceof TLRPC.TL_messageEmpty
                || !permitted(item,visible) || !safe(edit,visible)) return null;
        // A preview notification may carry the very same object, already mutated by Telegram.
        // Recreate the wrapper so Cell.bind refreshes its text, thumbnail and cached details.
        MessageObject fresh = new MessageObject(account,item,false,false);
        if (!safe(fresh,visible)) return null;
        if (gallery && !(switch (kind) {
            case 1 -> fresh.isPhoto();
            case 2 -> fresh.isVideo();
            case 3 -> fresh.isDocument();
            default -> fresh.isPhoto() || fresh.isVideo();
        })) return null;
        long bytes = size(fresh);
        if (!FeedPolicy.accepts(bytes,min,max,item.date,from,until)) return null;
        metadata.put(fresh, new RowInfo(rowId,bytes));
        return fresh;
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
            seen.clear();stale.clear();rows.clear();metadata.clear();adapter.notifyDataSetChanged();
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
        loadingPeer = source;
        pageEdits.clear();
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
            if (token!=generation || !active()) return;
            processing = new PageTask(token, source, page);
            processing.run();
        }));
    }

    /** Keep Telegram objects on the UI thread, but yield between small batches.
     * The adapter never sees a partial page or a count change before notification. */
    private final class PageTask implements Runnable {
        final TLGen_messages_Messages page;
        final ArrayList<MessageObject> accepted = new ArrayList<>();
        final int token;
        final long source;
        int cursor, last;
        long lastDid;
        PageTask(int token, long source, TLGen_messages_Messages page) {
            this.token = token;
            this.source = source;
            this.page = page;
        }

        private void consider(TLRPC.Message item, VentryChatActions.Visibility visible) {
            if (item==null || item.id<=0 || item.peer_id==null || item instanceof TLRPC.TL_messageEmpty) return;
            long did=MessageObject.getDialogId(item);
            if (did==0 || !gallery && did!=source) return;
            last=item.id;
            lastDid=did;
            String key=did+":"+item.id;
            if (seen.contains(key) || !permitted(item,visible)) return;
            MessageObject edit = pageEdits.get(key);
            if (edit != null && (edit.messageOwner.edit_date >= item.edit_date
                    || !permitted(edit.messageOwner,visible) || !safe(edit,visible))) {
                MessageObject fresh = replacement(edit,visible,++nextRowId);
                seen.add(key);
                if (fresh != null) accepted.add(fresh);
                return;
            }
            MessageObject message=new MessageObject(account,item,false,false);
            if (!safe(message,visible)) return;
            long bytes=size(message);
            if (!FeedPolicy.accepts(bytes,min,max,item.date,from,until)) return;
            seen.add(key);
            metadata.put(message,new RowInfo(++nextRowId,bytes));
            accepted.add(message);
        }

        public void run() {
            if (processing != this || token!=generation || !active()) return;
            long deadline = System.nanoTime() + 3_000_000L;
            int stop = Math.min(cursor + 8, page.messages.size());
            var visible = visibility();
            while (cursor < stop && rows.size()+accepted.size() < FeedPolicy.LIMIT) {
                consider(page.messages.get(cursor++),visible);
                if (System.nanoTime() >= deadline) break;
            }
            if (processing != this || token!=generation || !active()) return;
            if (cursor < page.messages.size() && rows.size()+accepted.size() < FeedPolicy.LIMIT) {
                list.postOnAnimation(this);
                return;
            }
            processing = null;
            int before = rows.size();
            for (MessageObject message : accepted) {
                // An edit, deletion or a peer's rights change may arrive between frame callbacks.
                if (changed(message) || !permitted(message.messageOwner,visible) || !visible.safeForward(message)) {
                    metadata.remove(message);
                    continue;
                }
                rows.add(message);
            }
            boolean done=last==0 || page instanceof TLGen_messages_Messages_messages;
            if (gallery) {
                ended=done || (offset==last && offsetPeer==lastDid && rate==page.next_rate) || ++pages>=30;
                offset=last;offsetPeer=lastDid;rate=page.next_rate;
            } else offsets.put(source,done || offsets.get(source)==last?-1:last);
            if (before != rows.size()) render();
            if (gallery || pending.isEmpty() || rows.size() >= FeedPolicy.LIMIT) finish();
            else AndroidUtilities.runOnUIThread(VentryFeed.this::next,150);
        }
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
                && !VentrySettings.rejectSearch(activity,account,m) && !VentrySettings.shouldConcealMessage(activity,account,m)
                && !VentrySettings.isFullyHiddenIncomingMessage(activity,account,m)
                && !VentrySettings.hideReplyPreview(activity,account,m)
                && !VentrySettings.hideOrdinaryHistoryMessage(activity,account,m.getDialogId()<0,m)
                && !VentrySettings.rejectRow(activity,account,m,false);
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
        // Preserve the reader's position when another channel inserts posts above it.
        int first = list.getFirstVisiblePosition();
        Cell anchor = !scrolling && list.getChildAt(0) instanceof Cell cell ? cell : null;
        int top = anchor == null ? 0 : anchor.getTop() - list.getPaddingTop();
        rows.sort((a,b)->{
            int bytes=largest?Long.compare(metadata.get(b).bytes,metadata.get(a).bytes):0;
            return bytes!=0?bytes:FeedPolicy.order(a.messageOwner.date,a.getDialogId(),a.getId(),
                    b.messageOwner.date,b.getDialogId(),b.getId());
        });
        int position = anchor != null && (first > 0 || top < 0) ? rows.indexOf(anchor.bound) : -1;
        adapter.notifyDataSetChanged();
        if (position >= 0 && position != first) list.setSelectionFromTop(position,top);
        if (!loading) summary();
    }
    private void finish() {
        loading=false;
        pageEdits.clear();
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
        MessageObject bound;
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
            if (bound == message) return;
            bound = message;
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
            RowInfo row = metadata.get(message);
            if (row.details == null) row.details = stamp.format(new Date(message.messageOwner.date*1000L))+
                    (row.bytes>0?"   ·   "+AndroidUtilities.formatFileSize(row.bytes):"");
            info.setText(row.details);
        }
    }

    private final class FeedAdapter extends BaseAdapter {
        public int getCount() {return rows.size();}
        public MessageObject getItem(int i) {return rows.get(i);}
        public boolean hasStableIds() {return true;}
        public long getItemId(int i) {
            return i < 0 || i >= rows.size() ? AdapterView.INVALID_ROW_ID : metadata.get(getItem(i)).id;
        }
        public View getView(int i,View recycled,ViewGroup parent) {
            Cell row=recycled instanceof Cell item?item:new Cell();
            row.bind(getItem(i));
            return row;
        }
    }
}
