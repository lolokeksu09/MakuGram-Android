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
    private final FrameLayout sample, portrait;
    private final LinearLayout row;
    private final TextView monogram, name, message, badge;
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
        dark = Theme.isCurrentThemeDark();
        animate = active.motion && !VentryTools.lite(context, host.userId)
                && (android.os.Build.VERSION.SDK_INT < 26 || android.animation.ValueAnimator.areAnimatorsEnabled());
        draft = active.studio == 0 ? VentryStudioData.defaults(5, active.index)
                : new VentryStudioData(active.studio, active.index, active.radiusDp, active.opacityPercent,
                        active.avatarDp, active.motionPercent);
        controls = new String[]{host.tr("Скругление", "Corner radius"), host.tr("Непрозрачность", "Opacity"),
                host.tr("Размер аватара", "Avatar size"), host.tr("Длительность анимаций", "Motion duration")};

        host.label(host.tr("Предпросмотр", "Preview"), true);
        sample = new FrameLayout(context);
        sample.setTag("studio-preview");
        sample.setPadding(dp(9), dp(9), dp(9), dp(9));
        row = new LinearLayout(context);
        row.setPaddingRelative(dp(8), dp(12), dp(12), dp(12));
        row.setGravity(Gravity.CENTER_VERTICAL);
        portrait = new FrameLayout(context);
        monogram = text("V", 21, true);
        monogram.setGravity(Gravity.CENTER);
        portrait.addView(monogram, new FrameLayout.LayoutParams(dp(52), dp(52), Gravity.CENTER));
        row.addView(portrait, new LinearLayout.LayoutParams(dp(56), dp(56)));
        LinearLayout words = new LinearLayout(context);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPaddingRelative(dp(9), 0, dp(6), 0);
        name = text("", 16, true);
        message = text(host.tr("Встречаемся в семь?", "See you at seven?"), 14, false);
        words.addView(name);
        words.addView(message);
        row.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        badge = text("2", 13, true);
        badge.setGravity(Gravity.CENTER);
        badge.setMinWidth(dp(25));
        badge.setMinHeight(dp(25));
        row.addView(badge);
        sample.addView(row, new FrameLayout.LayoutParams(-1, -2));
        page.addView(sample, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout strip = new LinearLayout(context);
        HorizontalScrollView rail = new HorizontalScrollView(context);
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
                pulse();
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
            p.setMarginEnd(dp(6));
            p.setMargins(0, dp(10), 0, dp(2));
            strip.addView(tile, p);
        }
        rail.post(() -> rail.scrollTo(Math.max(0, presets[draft.preset - 1].getRight() - rail.getWidth() + dp(8)), 0));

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
                public void onStopTrackingTouch(SeekBar s) { pulse(); }
                public void onProgressChanged(SeekBar s, int progress, boolean user) {
                    if (!user) return;
                    draft.values[id] = VentryStudioData.MIN[id] + progress;
                    showValue(id);
                    preview();
                }
            });
            page.addView(bar, new LinearLayout.LayoutParams(-1, dp(48)));
        }
        update(draft);
        if (!animate || !active.chats || active.black) {
            host.label(host.tr("Настройки AMOLED, экономии энергии и списка чатов имеют приоритет.",
                    "AMOLED, power saving and chat list preferences take priority."), false);
        }
        Button apply = new Button(context);
        apply.setTag("studio-apply");
        apply.setText(host.tr("Применить тему", "Apply theme"));
        apply.setAllCaps(false);
        apply.setTextSize(16);
        apply.setMinHeight(dp(50));
        apply.setTextColor(Color.WHITE);
        apply.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33ffffff),
                shape(VentryStyle.DAY[active.index], 16), null));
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
        preview();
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
        int accent = (dark ? VentryStyle.NIGHT : VentryStyle.DAY)[draft.accent];
        int radius = draft.values[0], size = dp(draft.values[2]);
        GradientDrawable panel = shape(color(VentryStyle.BACKDROP), radius + 5);
        panel.setStroke(dp(1), (accent & 0x00ffffff) | 0x40000000);
        sample.setBackground(panel);
        row.setBackground(shape(color(VentryStyle.SURFACE), radius));
        monogram.setBackground(shape(VentryStyle.DAY[draft.accent], radius));
        monogram.setTextColor(Color.WHITE);
        if (monogram.getLayoutParams().width != size)
            monogram.setLayoutParams(new FrameLayout.LayoutParams(size, size, Gravity.CENTER));
        name.setText(VentryStudioData.NAMES[draft.preset - 1]);
        name.setTextColor(color(VentryStyle.TEXT));
        message.setTextColor(color(VentryStyle.MUTED));
        badge.setBackground(shape(accent, 24));
        badge.setTextColor(dark ? 0xff101521 : Color.WHITE);
    }

    private void pulse() {
        badge.animate().cancel();
        badge.setScaleX(1f);
        badge.setScaleY(1f);
        if (!animate || draft.values[3] == 0) return;
        badge.setScaleX(0.72f);
        badge.setScaleY(0.72f);
        badge.animate().scaleX(1f).scaleY(1f).setDuration(draft.values[3] * 3L).start();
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
