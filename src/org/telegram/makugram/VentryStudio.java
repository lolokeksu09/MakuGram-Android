// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.makugram;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.Theme;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;

/** A draft belongs to this fragment's current view. Picking or importing never changes the active theme. */
final class VentryStudio {
    private static final int EXPORT = 21866, IMPORT = 21867;
    private static final WeakHashMap<MakuSettingsActivity, WeakReference<VentryStudio>> sessions = new WeakHashMap<>();
    private final MakuSettingsActivity host;
    private final LinearLayout page;
    private final Context context;
    private final int account;
    private final VentryStyle active;
    private final boolean dark, animate;
    private final TextView[] presets = new TextView[5], accents = new TextView[5], labels = new TextView[4];
    private final SeekBar[] sliders = new SeekBar[4];
    private final String[] controls;
    private final VentryStudioData saved;
    private final Preview sample;
    private final TextView heading;
    private final Button reset, apply;
    private final HorizontalScrollView rail;
    private VentryStudioData draft;
    private int request;
    private byte[] exportBytes;

    static void render(MakuSettingsActivity host) {
        VentryStudio studio = new VentryStudio(host);
        sessions.put(host, new WeakReference<>(studio));
    }

    static void close(MakuSettingsActivity host) {
        sessions.remove(host);
    }

    private static VentryStudio current(MakuSettingsActivity host) {
        WeakReference<VentryStudio> ref = sessions.get(host);
        return ref == null ? null : ref.get();
    }

    private boolean valid() {
        Activity a = host.getParentActivity();
        return current(host) == this && host.content == page && account == UserConfig.selectedAccount
                && host.getCurrentAccount() == account && host.accountValid() && !host.isPaused()
                && a != null && !a.isFinishing() && !a.isDestroyed();
    }

    private VentryStudio(MakuSettingsActivity host) {
        this.host = host;
        page = host.content;
        context = page.getContext();
        account = host.getCurrentAccount();
        active = VentryStyle.read(account, MakuSettings.prefs(context, host.userId));
        dark = active.black || Theme.isCurrentThemeDark();
        animate = active.motion && !VentryTools.lite(context, host.userId)
                && (android.os.Build.VERSION.SDK_INT < 26 || android.animation.ValueAnimator.areAnimatorsEnabled());
        saved = active.studio == 0 ? VentryStudioData.defaults(5, active.index)
                : new VentryStudioData(active.studio, active.index, active.radiusDp, active.opacityPercent,
                        active.avatarDp, active.motionPercent);
        draft = saved.copy();
        controls = new String[]{host.tr("Скругление", "Corner radius"), host.tr("Непрозрачность", "Opacity"),
                host.tr("Размер аватара", "Avatar size"), host.tr("Длительность анимаций", "Motion duration")};

        LinearLayout top = new LinearLayout(context);
        top.setGravity(Gravity.CENTER_VERTICAL);
        heading = text("", 17, true);
        heading.setPaddingRelative(dp(5), 0, dp(4), 0);
        if (android.os.Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        top.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
        reset = previewButton(host.tr("Вернуть", "Revert"), "studio-reset");
        reset.setContentDescription(host.tr("Отменить изменения темы", "Discard theme changes"));
        sample = new Preview();
        reset.setOnClickListener(v -> {
            update(saved.copy());
            showSelectedPreset();
            sample.pulse();
        });
        top.addView(reset, new LinearLayout.LayoutParams(-2, -2));
        page.addView(top, new LinearLayout.LayoutParams(-1, -2));
        page.addView(sample, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout strip = new LinearLayout(context);
        rail = new HorizontalScrollView(context);
        rail.setHorizontalScrollBarEnabled(false);
        rail.addView(strip);
        page.addView(rail, new LinearLayout.LayoutParams(-1, -2));
        for (int i = 0; i < presets.length; i++) {
            int id = i + 1;
            TextView tile = presets[i] = text(VentryStudioData.NAMES[i], 14, true);
            tile.setTag("studio-preset-" + id);
            tile.setGravity(Gravity.CENTER);
            tile.setMinHeight(dp(48));
            tile.setFocusable(true);
            tile.setPadding(dp(14), dp(8), dp(14), dp(8));
            tile.setOnClickListener(v -> {
                update(VentryStudioData.defaults(id, draft.accent));
                showSelectedPreset();
                sample.pulse();
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
            p.setMarginEnd(dp(6));
            p.setMargins(0, dp(10), 0, dp(2));
            strip.addView(tile, p);
        }
        rail.addOnLayoutChangeListener((view, left, topY, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (right - left != oldRight - oldLeft) showSelectedPreset();
        });

        LinearLayout colors = new LinearLayout(context);
        String[] colorNames = {host.tr("Синий", "Blue"), host.tr("Фиолетовый", "Violet"), host.tr("Розовый", "Pink"),
                host.tr("Янтарный", "Amber"), host.tr("Бирюзовый", "Teal")};
        for (int i = 0; i < accents.length; i++) {
            int id = i;
            FrameLayout box = new FrameLayout(context);
            TextView dot = accents[i] = text("", 16, true);
            dot.setGravity(Gravity.CENTER);
            dot.setTextColor(Color.WHITE);
            dot.setBackground(shape(VentryStyle.DAY[i], 16));
            box.addView(dot, new FrameLayout.LayoutParams(dp(32), dp(32), Gravity.CENTER));
            box.setFocusable(true);
            box.setContentDescription(host.tr("Акцент, ", "Accent, ") + colorNames[i]);
            box.setOnClickListener(v -> update(new VentryStudioData(draft.preset, id, draft.values)));
            colors.addView(box, new LinearLayout.LayoutParams(0, dp(48), 1));
        }
        page.addView(colors, new LinearLayout.LayoutParams(-1, -2));

        for (int i = 0; i < sliders.length; i++) {
            int id = i;
            labels[i] = host.label("", false);
            labels[i].setPaddingRelative(dp(6), dp(5), dp(6), 0);
            SeekBar bar = sliders[i] = new SeekBar(context);
            bar.setTag("studio-slider-" + i);
            bar.setMax(VentryStudioData.MAX[i] - VentryStudioData.MIN[i]);
            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                public void onStartTrackingTouch(SeekBar s) {}
                public void onStopTrackingTouch(SeekBar s) { sample.pulse(); }
                public void onProgressChanged(SeekBar s, int progress, boolean user) {
                    if (!user) return;
                    draft.values[id] = VentryStudioData.MIN[id] + progress;
                    showValue(id);
                    preview();
                }
            });
            page.addView(bar, new LinearLayout.LayoutParams(-1, dp(48)));
        }
        if (!animate || !active.chats || active.black) {
            host.label(host.tr("Настройки AMOLED, экономии энергии и списка чатов имеют приоритет.",
                    "AMOLED, power saving and chat list preferences take priority."), false);
        }
        apply = new Button(context);
        apply.setTag("studio-apply");
        apply.setText(host.tr("Применить тему", "Apply theme"));
        apply.setAllCaps(false);
        apply.setTextSize(16);
        apply.setMinHeight(dp(50));
        apply.setTextColor(Color.WHITE);
        update(draft);
        apply.setOnClickListener(v -> save(false));
        page.addView(apply, new LinearLayout.LayoutParams(-1, -2));
        if (active.studio != 0)
            host.button(host.tr("Отключить Studio", "Turn off Studio"), () -> save(true));
        host.label(host.tr("Файл темы", "Theme file"), true);
        host.button(host.tr("Открыть тему", "Open theme"), () -> pick(IMPORT));
        host.button(host.tr("Сохранить тему в файл", "Save theme to file"), () -> pick(EXPORT));
        host.label(host.tr("Файл содержит только оформление. После открытия проверьте тему и нажмите «Применить тему».",
                "Only appearance is shared. Review an imported theme before tapping Apply theme."), false);
    }

    private TextView text(String value, int size, boolean medium) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(size);
        if (medium) view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return view;
    }

    private static GradientDrawable shape(int color, int radius) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(radius));
        return bg;
    }

    private void update(VentryStudioData value) {
        draft = value;
        int accent = (dark ? VentryStyle.NIGHT : VentryStyle.DAY)[draft.accent];
        for (int i = 0; i < presets.length; i++) {
            boolean checked = draft.preset == i + 1;
            GradientDrawable bg = shape(VentryStyle.palette(i + 1, dark, VentryStyle.SURFACE, 100, draft.accent), 16);
            bg.setStroke(dp(checked ? 2 : 1), checked ? accent : 0x508996aa);
            presets[i].setSelected(checked);
            presets[i].setTextColor(VentryStyle.palette(i + 1, dark, VentryStyle.TEXT, 100, draft.accent));
            presets[i].setBackground(bg);
            accents[i].setText(i == draft.accent ? "✓" : "");
            ((View) accents[i].getParent()).setSelected(i == draft.accent);
        }
        for (int i = 0; i < sliders.length; i++) {
            SeekBar s = sliders[i];
            s.setProgress(draft.values[i] - VentryStudioData.MIN[i]);
            ColorStateList tint = ColorStateList.valueOf(active.black ? VentryStyle.NIGHT[draft.accent] : accent);
            s.setProgressTintList(tint);
            s.setThumbTintList(tint);
            showValue(i);
        }
        heading.setText(VentryStudioData.NAMES[draft.preset - 1]);
        heading.setTextColor(color(VentryStyle.TEXT));
        apply.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33ffffff),
                shape(VentryStyle.DAY[draft.accent], 16), null));
        reset.setTextColor(accent);
        reset.setBackground(new RippleDrawable(ColorStateList.valueOf(0x308996aa), null, shape(Color.WHITE, 14)));
        preview();
    }

    private void showSelectedPreset() {
        TextView selected = presets[draft.preset - 1];
        int center = (selected.getLeft() + selected.getRight() - rail.getWidth()) / 2;
        rail.scrollTo(Math.max(0, center), 0);
    }

    private void showValue(int id) {
        String value = controls[id] + "   " + draft.values[id] + (id == 0 || id == 2 ? " dp" : "%");
        labels[id].setText(value);
        sliders[id].setContentDescription(value);
    }

    private int color(int role) {
        return VentryStyle.palette(draft.preset, dark, role, draft.values[1], draft.accent);
    }

    private void preview() {
        reset.setEnabled(!saved.matches(draft));
        reset.setAlpha(reset.isEnabled() ? 1f : .45f);
        sample.refresh();
    }

    private Button previewButton(String title, String tag) {
        Button button = new Button(context);
        button.setStateListAnimator(null);
        button.setElevation(0f);
        button.setAllCaps(false);
        button.setLetterSpacing(0f);
        button.setTextSize(15);
        button.setText(title);
        button.setTag(tag);
        button.setMinHeight(dp(48));
        button.setPadding(dp(10), dp(6), dp(10), dp(6));
        return button;
    }

    /** The scenes use only local sample text. Switching views never opens or reads a dialog. */
    private final class Preview extends LinearLayout {
        private final String sender = host.tr("Мира", "Mira");
        private final String question = host.tr("В семь у метро?", "Metro at seven?");
        private final Button chats = previewButton(host.tr("Чаты", "Chats"), "studio-show-list");
        private final Button dialog = previewButton(host.tr("Диалог", "Chat"), "studio-show-chat");
        private final Button night = previewButton("", "studio-night");
        private final GradientDrawable chatsFill = tabFill(chats), dialogFill = tabFill(dialog), nightFill = tabFill(night);
        private boolean previewDark = dark;
        private final LinearLayout list = column(), chat = column();
        private final LinearLayout incoming = column(), outgoing = column();
        private final TextView[] avatars = new TextView[3];
        private final TextView badge = text("2", 13, true);
        private final View divider = new View(context), line = new View(context);
        private final List<TextView> primary = new ArrayList<>();
        private final List<TextView> secondary = new ArrayList<>();
        private final List<TextView> tinted = new ArrayList<>();
        private boolean conversation;

        Preview() {
            super(VentryStudio.this.context);
            setOrientation(VERTICAL);
            setTag("studio-preview");
            setPadding(dp(8), dp(6), dp(8), dp(8));
            LinearLayout tabs = new LinearLayout(context);
            tabs.addView(chats, new LayoutParams(0, -2, 1));
            tabs.addView(dialog, new LayoutParams(0, -2, 1));
            LayoutParams mode = new LayoutParams(0, -2, 1);
            mode.setMarginStart(dp(6));
            tabs.addView(night, mode);
            tabs.setBaselineAligned(false);
            night.setOnClickListener(v -> {
                previewDark = !previewDark;
                describeLighting();
                refresh();
            });
            chats.setOnClickListener(v -> select(false));
            dialog.setOnClickListener(v -> select(true));
            addView(tabs, new LayoutParams(-1, -2));

            list.setTag("studio-list");
            list.addView(contact(0, sender, question, "18:36"));
            LayoutParams inset = new LayoutParams(-1, 1);
            inset.setMarginStart(dp(73));
            inset.setMarginEnd(dp(12));
            list.addView(divider, inset);
            list.addView(contact(1, host.tr("Путешествия", "Travel"), host.tr("Альбом из 6 фото", "Album of 6 photos"), "17:14"));

            chat.setTag("studio-chat");
            LinearLayout first = new LinearLayout(context);
            first.setGravity(Gravity.BOTTOM);
            first.addView(portrait(2, sender));
            incoming.setPadding(dp(13), dp(8), dp(13), dp(8));
            incoming.addView(copy(sender, 14, true, tinted));
            incoming.addView(copy(question, 15, false, primary));
            incoming.addView(stamp("18:36", secondary));
            LayoutParams bubble = new LayoutParams(-2, -2);
            bubble.setMarginStart(dp(6));
            first.addView(incoming, bubble);
            chat.addView(first, new LayoutParams(-1, -2));

            outgoing.setPadding(dp(13), dp(9), dp(13), dp(8));
            LinearLayout reply = new LinearLayout(context);
            reply.addView(line, new LayoutParams(dp(3), -1));
            TextView quote = copy(question, 13, false, primary);
            quote.setPaddingRelative(dp(8), dp(1), 0, dp(1));
            quote.setContentDescription(host.tr("Ответ на сообщение, ", "Reply to, ") + question);
            reply.addView(quote, new LayoutParams(-2, -2));
            outgoing.addView(reply);
            TextView answer = copy(host.tr("Да, до встречи!", "Yes, see you!"), 15, false, primary);
            answer.setPadding(0, dp(3), 0, 0);
            outgoing.addView(answer);
            TextView delivery = stamp("18:37  ✓✓", primary);
            delivery.setContentDescription(host.tr("18:37, прочитано", "18:37, read"));
            outgoing.addView(delivery);
            LayoutParams last = new LayoutParams(-2, -2);
            last.gravity = Gravity.END;
            last.topMargin = dp(6);
            chat.addView(outgoing, last);

            // INVISIBLE keeps the stage stable when changing the preview or adjusting the avatar.
            FrameLayout stage = new FrameLayout(context);
            stage.addView(list, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL));
            stage.addView(chat, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL));
            LayoutParams scene = new LayoutParams(-1, -2);
            scene.topMargin = dp(7);
            addView(stage, scene);
            describeLighting();
            select(false);
        }

        private void describeLighting() {
            night.setText(previewDark ? host.tr("День", "Day") : host.tr("Ночь", "Night"));
            night.setContentDescription(previewDark ? host.tr("Показать днём", "Preview in daylight")
                    : host.tr("Показать ночью", "Preview at night"));
        }

        private LinearLayout column() {
            LinearLayout box = new LinearLayout(context);
            box.setOrientation(VERTICAL);
            return box;
        }

        private TextView copy(String value, int size, boolean medium, List<TextView> group) {
            TextView label = text(value, size, medium);
            label.setIncludeFontPadding(false);
            group.add(label);
            return label;
        }

        private TextView stamp(String time, List<TextView> group) {
            TextView label = copy(time, 12, false, group);
            label.setGravity(Gravity.END);
            label.setPadding(0, dp(2), 0, 0);
            return label;
        }

        private FrameLayout portrait(int index, String title) {
            FrameLayout holder = new FrameLayout(context);
            holder.setLayoutParams(new LayoutParams(dp(56), dp(56)));
            TextView avatar = avatars[index] = text(title.substring(0, 1), 18, true);
            avatar.setTextColor(Color.WHITE);
            avatar.setGravity(Gravity.CENTER);
            avatar.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            holder.addView(avatar, new FrameLayout.LayoutParams(dp(52), dp(52), Gravity.CENTER));
            return holder;
        }

        private LinearLayout contact(int id, String who, String message, String time) {
            LinearLayout row = new LinearLayout(context);
            row.setPaddingRelative(dp(8), dp(9), dp(12), dp(9));
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(portrait(id, who));
            LinearLayout words = column();
            words.setPaddingRelative(dp(9), 0, dp(6), 0);
            TextView name = copy(who, 16, true, primary);
            TextView detail = copy(message, 14, false, id == 0 ? secondary : tinted);
            detail.setPadding(0, dp(3), 0, 0);
            name.setMaxLines(1);
            detail.setMaxLines(1);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            detail.setEllipsize(android.text.TextUtils.TruncateAt.END);
            words.addView(name);
            words.addView(detail);
            row.addView(words, new LayoutParams(0, -2, 1));
            LinearLayout meta = column();
            meta.setGravity(Gravity.END);
            meta.addView(stamp(time, id == 0 ? tinted : secondary));
            if (id == 0) {
                badge.setGravity(Gravity.CENTER);
                badge.setMinWidth(dp(23));
                badge.setMinHeight(dp(23));
                badge.setContentDescription(host.tr("Два непрочитанных сообщения", "Two unread messages"));
                LayoutParams counter = new LayoutParams(-2, -2);
                counter.topMargin = dp(4);
                meta.addView(badge, counter);
            }
            row.addView(meta, new LayoutParams(-2, -2));
            return row;
        }

        private void select(boolean showChat) {
            conversation = showChat;
            list.setVisibility(showChat ? INVISIBLE : VISIBLE);
            chat.setVisibility(showChat ? VISIBLE : INVISIBLE);
            chats.setSelected(!showChat);
            dialog.setSelected(showChat);
            refresh();
        }

        private int tone(int role) {
            return VentryStyle.palette(draft.preset, previewDark, role, draft.values[1], draft.accent);
        }

        // Reuse shapes while dragging the sliders, including the ripple underneath each control.
        private void paint(View view, int color, int radius) {
            if (view.getBackground() instanceof GradientDrawable shape) {
                shape.setColor(color);
                shape.setCornerRadius(dp(radius));
            } else {
                view.setBackground(shape(color, radius));
            }
        }

        private GradientDrawable tabFill(Button button) {
            GradientDrawable fill = shape(Color.TRANSPARENT, 15);
            button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x308996aa), fill, shape(Color.WHITE, 15)));
            return fill;
        }

        void refresh() {
            int accent = (previewDark ? VentryStyle.NIGHT : VentryStyle.DAY)[draft.accent];
            int surface = tone(VentryStyle.SURFACE), ink = tone(VentryStyle.TEXT);
            int radius = draft.values[0], size = dp(draft.values[2]);
            paint(this, tone(VentryStyle.BACKDROP), radius + 6);
            chats.setTextColor(conversation ? ink : accent);
            dialog.setTextColor(conversation ? accent : ink);
            chatsFill.setColor(conversation ? Color.TRANSPARENT : surface);
            dialogFill.setColor(conversation ? surface : Color.TRANSPARENT);
            night.setTextColor(ink);
            nightFill.setStroke(dp(1), (ink & 0x00ffffff) | 0x40000000);
            for (TextView label : primary) label.setTextColor(ink);
            for (TextView label : secondary) label.setTextColor(tone(VentryStyle.MUTED));
            for (TextView label : tinted) label.setTextColor(accent);
            for (int i = 0; i < avatars.length; i++) {
                TextView avatar = avatars[i];
                int index = i == 1 ? (draft.accent + 2) % VentryStyle.DAY.length : draft.accent;
                paint(avatar, VentryStyle.DAY[index], radius);
                if (avatar.getLayoutParams().width != size)
                    avatar.setLayoutParams(new FrameLayout.LayoutParams(size, size, Gravity.CENTER));
            }
            paint(list, surface, radius);
            divider.setBackgroundColor((ink & 0x00ffffff) | 0x20000000);
            paint(badge, accent, 24);
            badge.setTextColor(previewDark ? 0xff09101e : Color.WHITE);
            paint(incoming, surface, Math.min(20, radius));
            paint(line, accent, 2);
            paint(outgoing, VentryStudioData.outgoing(surface, accent, previewDark), Math.min(20, radius));
        }

        void pulse() {
            View target = conversation ? outgoing : badge;
            target.animate().cancel();
            target.setScaleX(1f);
            target.setScaleY(1f);
            if (!animate || draft.values[3] == 0) return;
            float from = conversation ? .94f : .72f;
            target.setScaleX(from);
            target.setScaleY(from);
            target.animate().scaleX(1f).scaleY(1f).setDuration(draft.values[3] * 3L).start();
        }
    }

    private void save(boolean disable) {
        if (!valid()) return;
        SharedPreferences prefs = MakuSettings.prefs(context, host.userId);
        SharedPreferences.Editor edit = prefs.edit();
        if (disable) {
            edit.remove("studioPreset").remove("studioRadius").remove("studioOpacity")
                    .remove("studioAvatar").remove("studioMotion");
        } else {
            edit.putInt("studioPreset", draft.preset).putInt("v3Accent", draft.accent)
                    .putInt("studioRadius", draft.values[0]).putInt("studioOpacity", draft.values[1])
                    .putInt("studioAvatar", draft.values[2]).putInt("studioMotion", draft.values[3]);
        }
        edit.apply();
        VentryStyle.read(account, prefs);
        Theme.refreshThemeColors(false, true);
        toast(disable ? host.tr("Studio отключена", "Studio turned off") : host.tr("Тема применена", "Theme applied"));
        host.refreshV3();
    }

    private void toast(String message) {
        if (valid()) Toast.makeText(context, message, Toast.LENGTH_SHORT).show();
    }

    private void pick(int code) {
        if (!valid() || request != 0) return;
        boolean export = code == EXPORT;
        Intent picker = new Intent(export ? Intent.ACTION_CREATE_DOCUMENT : Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_LOCAL_ONLY, true).setType("text/plain");
        if (export) picker.putExtra(Intent.EXTRA_TITLE, "VentryGram-" + VentryStudioData.NAMES[draft.preset - 1] + ".txt");
        request = code;
        exportBytes = export ? draft.encode() : null;
        try {
            host.startActivityForResult(picker, code);
        } catch (RuntimeException e) {
            request = 0;
            toast(host.tr("Не удалось открыть выбор файла", "Could not open document picker"));
        }
    }

    static boolean onActivityResult(MakuSettingsActivity host, int code, int result, Intent data) {
        if (code != IMPORT && code != EXPORT) return false;
        VentryStudio studio = current(host);
        if (studio == null || studio.request != code) return true;
        Uri uri = data == null ? null : data.getData();
        if (result != Activity.RESULT_OK || uri == null || host.getParentActivity() == null) {
            studio.request = 0;
            return true;
        }
        studio.request = -1;
        host.getParentActivity().getWindow().getDecorView().post(() -> {
            if (!studio.valid()) {
                studio.request = 0;
                return;
            }
            new Thread(() -> studio.transfer(code, uri), "VentryThemeIO").start();
        });
        return true;
    }

    private void transfer(int code, Uri uri) {
        try {
            Context app = context.getApplicationContext();
            if (!"content".equals(uri.getScheme()) || !DocumentsContract.isDocumentUri(app, uri)
                    || AndroidUtilities.isInternalUri(uri)) throw new IOException();
            VentryStudioData imported;
            if (code == IMPORT) {
                try (InputStream input = app.getContentResolver().openInputStream(uri)) {
                    imported = VentryStudioData.decode(input);
                }
            } else {
                try (OutputStream out = app.getContentResolver().openOutputStream(uri, "wt")) {
                    if (out == null) throw new IOException();
                    out.write(exportBytes);
                }
                imported = null;
            }
            AndroidUtilities.runOnUIThread(() -> {
                request = 0;
                if (!valid()) return;
                if (imported == null) {
                    toast(host.tr("Тема сохранена", "Theme saved"));
                } else {
                    update(imported);
                    showSelectedPreset();
                    sample.requestRectangleOnScreen(new android.graphics.Rect(0, 0, sample.getWidth(), sample.getHeight()));
                    toast(host.tr("Тема открыта для просмотра", "Theme opened in preview"));
                }
            });
        } catch (IOException | RuntimeException error) {
            AndroidUtilities.runOnUIThread(() -> {
                request = 0;
                toast(code == IMPORT ? host.tr("Не удалось прочитать тему. Настройки не изменены.",
                        "Invalid or inaccessible theme. Settings unchanged.")
                        : host.tr("Не удалось сохранить тему", "Could not save theme"));
            });
        }
    }
}
