// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.ventrygram;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.Theme;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;

/** A draft belongs to this fragment's current view. Picking or importing never changes the active theme. */
final class VentryStudio {
    private static final int EXPORT = 21866, IMPORT = 21867;
    private static final WeakHashMap<VentrySettingsActivity, WeakReference<VentryStudio>> sessions = new WeakHashMap<>();
    private final VentrySettingsActivity host;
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
    private final Button reset, apply, hexButton;
    private final Button[] options = new Button[12];
    private final SeekBar[] geometry = new SeekBar[3];
    private final LinearLayout messageEditor;
    private final TextView glassHint;
    private final Button tabOrder;
    private final Button[] tints = new Button[3];
    private final List<String[]> choices = new ArrayList<>();
    private final List<String> optionNames = new ArrayList<>();
    private final TextView avatarHint;
    private static final String PREVIOUS = "studioPreviousV3";
    private final HorizontalScrollView rail;
    private LinearLayout colors;
    private int themeStart, listStart, dialogStart, profileStart, extrasEnd;
    private VentryStudioData draft;
    private int dayAccent, nightAccent;
    private int request;
    private byte[] exportBytes;

    static void render(VentrySettingsActivity host, VentryStudioData restored) {
        VentryStudio studio = new VentryStudio(host);
        sessions.put(host, new WeakReference<>(studio));
        if (restored != null) {
            studio.update(restored);
            studio.showSelectedPreset();
        }
    }

    static void close(VentrySettingsActivity host) {
        sessions.remove(host);
    }

    private static VentryStudio current(VentrySettingsActivity host) {
        WeakReference<VentryStudio> ref = sessions.get(host);
        return ref == null ? null : ref.get();
    }

    static boolean isDirty(VentrySettingsActivity host) {
        VentryStudio studio = current(host);
        return host != null && studio != null && studio.page == host.content && !studio.saved.matches(studio.draft);
    }

    static VentryStudioData copyDraft(VentrySettingsActivity host) {
        VentryStudio studio = current(host);
        return studio != null && studio.page == host.content && !studio.saved.matches(studio.draft)
                ? studio.draft.copy() : null;
    }

    static void reveal(VentrySettingsActivity host, String tag) {
        VentryStudio studio = current(host);
        if (studio != null) studio.sample.select(sceneFor(tag, host.studioScene));
    }

    static int sceneFor(String tag, int fallback) {
        if (tag == null) return fallback;
        return switch (tag) {
            case "studio-compact-profile", "v3ProfileStyle" -> 2;
            case "studio-hex", "studio-slider-0", "studio-slider-1", "studio-slider-3", "studio-accent-0" -> 3;
            case "studio-message-editor", "studio-in-tint", "studio-out-tint", "v30Work.color.",
                    "studio-in-radius", "studio-out-radius", "studio-spacing", "studio-clock" -> 1;
            case "studio-glass-mode", "studio-nav-order", "studio-nav-icons", "studio-nav-tint",
                    "studio-avatar-shape", "studio-density", "studio-tabs", "studio-slider-2",
                    "v3ChatStyle", "v21UnreadMark", "studio-preview-size", "studio-row-gap" -> 0;
            default -> fallback;
        };
    }

    private boolean valid() {
        Activity a = host.getParentActivity();
        return current(host) == this && host.content == page && account == UserConfig.selectedAccount
                && host.getCurrentAccount() == account && host.accountValid() && !host.isPaused()
                && a != null && !a.isFinishing() && !a.isDestroyed();
    }

    private VentryStudio(VentrySettingsActivity host) {
        this.host = host;
        page = host.content;
        context = page.getContext();
        account = host.getCurrentAccount();
        active = VentryStyle.read(account, VentrySettings.prefs(context, host.userId));
        // The active fragment can have its own dark provider, independent of Telegram's global theme.
        dark = Color.green(host.getThemedColor(Theme.key_windowBackgroundWhite)) < 128;
        animate = active.motion && !VentryTools.lite(context, host.userId)
                && (android.os.Build.VERSION.SDK_INT < 26 || android.animation.ValueAnimator.areAnimatorsEnabled());
        saved = active.studio == 0 ? VentryStudioData.defaults(5, active.index)
                : new VentryStudioData(active.studio, active.index, active.radiusDp, active.opacityPercent,
                        active.avatarDp, active.motionPercent);
        saved.hex = active.hex;
        saved.shape = active.shape;
        saved.navigation = active.navigation;
        saved.density = active.density;
        saved.inBubble = active.inBubble;
        saved.outBubble = active.outBubble;
        saved.spacing = active.spacing;
        saved.mini = active.mini;
        saved.clock = active.clock;
        saved.inTint = active.inTint;
        saved.outTint = active.outTint;
        saved.navTint = active.navTint;
        saved.previewSize = active.previewSize;
        saved.rowGap = active.rowGap;
        saved.navOrder = active.navOrder;
        saved.navIcons = active.navIcons;
        saved.glassMode = active.glassMode;
        draft = saved.copy();
        readAccent();
        controls = new String[]{host.tr("Скругление карточек", "Card corners"), host.tr("Непрозрачность", "Opacity"),
                host.tr("Размер аватара", "Avatar size"), host.tr("Длительность анимаций", "Motion duration")};

        LinearLayout top = new LinearLayout(context);
        top.setGravity(Gravity.CENTER_VERTICAL);
        heading = text("", 17, true);
        heading.setPaddingRelative(dp(5), 0, dp(4), 0);
        heading.setMaxLines(2);
        heading.setEllipsize(android.text.TextUtils.TruncateAt.END);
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
        top.addView(sample.night, new LinearLayout.LayoutParams(-2, -2));
        top.addView(reset, new LinearLayout.LayoutParams(-2, -2));
        page.addView(top, new LinearLayout.LayoutParams(-1, -2));
        page.addView(sample, new LinearLayout.LayoutParams(-1, -2));

        messageEditor = new LinearLayout(context);
        messageEditor.setTag("studio-message-editor");
        messageEditor.setOrientation(LinearLayout.VERTICAL);
        page.addView(messageEditor, new LinearLayout.LayoutParams(-1, -2));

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
                update(draft.copyOptions(VentryStudioData.defaults(id, draft.accent)));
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

        colors = new LinearLayout(context);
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
            box.setTag("studio-accent-" + id);
            box.setContentDescription(host.tr("Акцент, ", "Accent, ") + colorNames[i]);
            box.setOnClickListener(v -> {
                VentryStudioData next = draft.copyOptions(new VentryStudioData(draft.preset, id, draft.values));
                next.hex = -1;
                update(next);
            });
            colors.addView(box, new LinearLayout.LayoutParams(0, dp(48), 1));
        }
        hexButton = previewButton("HEX", "studio-hex");
        hexButton.setOnClickListener(v -> pickHex(-1));
        hexButton.setMinWidth(dp(58));
        hexButton.setMinimumWidth(dp(58));
        colors.addView(hexButton, new LinearLayout.LayoutParams(-2, -2));
        page.addView(colors, new LinearLayout.LayoutParams(-1, -2));

        option("studio-density", host.tr("Плотность списка", "Row density"),
                host.tr("Обычная", "Standard"), host.tr("Компактная", "Compact"), host.tr("Плотная", "Dense"));
        option("studio-avatar-shape", host.tr("Аватары", "Avatars"),
                host.tr("Как карточки", "Match cards"), host.tr("Круг", "Circle"), host.tr("Квадрат", "Square"));
        option("studio-in-radius", host.tr("Скругление входящих", "Incoming corners"), sizes(17));
        option("studio-out-radius", host.tr("Скругление исходящих", "Outgoing corners"), sizes(17));
        option("studio-spacing", host.tr("Интервал сообщений", "Message gap"), sizes(6));
        option("studio-compact-profile", host.tr("Шапка профиля", "Profile header"),
                host.tr("Полная", "Full"), host.tr("Компактная", "Compact"));
        option("studio-tabs", host.tr("Нижняя панель", "Bottom bar"),
                host.tr("С подписями", "Labels"), host.tr("Значки", "Icons"), host.tr("Подпись активной", "Active label"));
        option("studio-clock", host.tr("Время и галочки", "Time and checks"),
                host.tr("Как в теме", "Theme"), host.tr("Акцент", "Accent"), host.tr("Контрастные", "High contrast"));
        option("studio-preview-size", host.tr("Текст превью", "Preview text"),
                host.tr("Авто", "Auto"), "14", "15", "16");
        option("studio-row-gap", host.tr("Интервал чатов", "Chat gap"), sizes(4));
        tabOrder = previewButton("", "studio-nav-order");
        tabOrder.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        tabOrder.setPaddingRelative(dp(15), dp(10), dp(15), dp(10));
        tabOrder.setOnClickListener(v -> editTabs());
        LinearLayout.LayoutParams orderParams = new LinearLayout.LayoutParams(-1, -2);
        orderParams.topMargin = dp(4);
        page.addView(tabOrder, orderParams);
        option("studio-nav-icons", host.tr("Значки панели", "Bar icons"), "Telegram", "Ventry");
        option("studio-glass-mode", host.tr("Стекло панели", "Bar finish"),
                "Liquid Glass", host.tr("Матовое", "Frosted"), host.tr("Сплошной фон", "Solid"));
        // Keep the effect switch next to the preview even on a short screen.
        page.removeView(options[11]);
        page.addView(options[11], page.indexOfChild(sample) + 1);
        glassHint = text("", 13, false);
        glassHint.setPaddingRelative(dp(8), dp(6), dp(8), dp(3));
        page.addView(glassHint, page.indexOfChild(options[11]) + 1, new LinearLayout.LayoutParams(-1, -2));
        String[] tintTags = {"studio-in-tint", "studio-out-tint", "studio-nav-tint"};
        for (int i = 0; i < tints.length; i++) {
            int target = i;
            Button tint = tints[i] = previewButton("", tintTags[i]);
            tint.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            tint.setPaddingRelative(dp(15), dp(10), dp(15), dp(10));
            tint.setCompoundDrawablePadding(dp(10));
            tint.setOnClickListener(v -> pickHex(target));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
            params.topMargin = dp(4);
            page.addView(tint, params);
        }
        avatarHint = host.label("", false);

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
        if (!animate || !active.chats || !active.profile || active.black) {
            host.label(host.tr("Настройки AMOLED, экономии энергии и стиля чатов и профиля имеют приоритет.",
                    "AMOLED, power saving, chat list and profile preferences take priority."), false);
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
        themeStart = page.getChildCount();
        SharedPreferences prefs = VentrySettings.prefs(context, host.userId);
        host.themeOptions(prefs);
        String previous;
        try {
            previous = VentrySettings.prefs(context, host.userId).getString(PREVIOUS, "");
        } catch (ClassCastException invalid) {
            previous = "";
        }
        if (!previous.isEmpty()) {
            try {
                VentryStudioData rollback = VentryStudioData.decode(new ByteArrayInputStream(previous.getBytes(StandardCharsets.US_ASCII)));
                if (!rollback.matches(saved)) host.button(host.tr("Посмотреть предыдущую тему", "Preview previous theme"), () -> {
                    if (!valid()) return;
                    update(rollback.copy());
                    showSelectedPreset();
                    sample.requestRectangleOnScreen(new android.graphics.Rect(0, 0, sample.getWidth(), sample.getHeight()));
                });
            } catch (IOException ignored) {
                // A stale local history slot should not prevent editing the current theme.
            }
        }
        if (active.studio != 0)
            host.button(host.tr("Отключить Studio", "Turn off Studio"), () -> save(true));
        host.label(host.tr("Файл темы", "Theme file"), true);
        host.button(host.tr("Открыть тему", "Open theme"), () -> pick(IMPORT));
        host.button(host.tr("Сохранить тему в файл", "Save theme to file"), () -> pick(EXPORT));
        host.label(host.tr("Файл содержит только оформление. После открытия проверьте тему и нажмите «Применить тему».",
                "Only appearance is shared. Review an imported theme before tapping Apply theme."), false);
        listStart = page.getChildCount();
        host.listOptions(prefs);
        dialogStart = page.getChildCount();
        host.chatThemes();
        profileStart = page.getChildCount();
        host.profileOptions(prefs);
        extrasEnd = page.getChildCount();
        sample.select(host.studioScene);
    }

    private static String[] sizes(int max) {
        String[] result = new String[max + 1];
        for (int i = 0; i <= max; i++) result[i] = i + " dp";
        return result;
    }

    private void option(String tag, String title, String... values) {
        int id = choices.size();
        choices.add(values);
        optionNames.add(title);
        Button button = options[id] = previewButton("", tag);
        button.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        button.setPaddingRelative(dp(15), dp(10), dp(15), dp(10));
        button.setOnClickListener(v -> {
            if (!valid()) return;
            host.showDialog(new AlertDialog.Builder(host.getParentActivity())
                    .setTitle(title).setSingleChoiceItems(values, selection(id), (dialog, index) -> {
                        dialog.dismiss();
                        if (!valid()) return;
                        switch (id) {
                            case 0: draft.density = index; break;
                            case 1: draft.shape = index; break;
                            case 2: draft.inBubble = index; break;
                            case 3: draft.outBubble = index; break;
                            case 4: draft.spacing = index; break;
                            case 5: draft.mini = index == 1; break;
                            case 6: draft.navigation = index; break;
                            case 7: draft.clock = index; break;
                            case 8: draft.previewSize = index; break;
                            case 9: draft.rowGap = index; break;
                            case 10: draft.navIcons = index; break;
                            case 11: draft.glassMode = index; break;
                        }
                        update(draft);
                        sample.pulse();
                    }).setNegativeButton(android.R.string.cancel, null).create());
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(4);
        if (id < 2 || id > 4) {
            page.addView(button, params);
            return;
        }
        // The text button still opens the exact-value picker for keyboard / switch access.
        int axis = id - 2;
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        button.setTextSize(14);
        button.setPaddingRelative(dp(10), dp(6), dp(6), dp(6));
        row.addView(button, new LinearLayout.LayoutParams(0, -2, 1.15f));
        SeekBar slider = geometry[axis] = new SeekBar(context);
        slider.setTag("studio-geometry-" + axis);
        slider.setMax(values.length - 1);
        slider.setSaveEnabled(false);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
            public void onProgressChanged(SeekBar s, int progress, boolean user) {
                if (draft.geometry(axis) == progress) return;
                draft.geometry(axis, progress);
                showGeometry(axis);
                reset.setEnabled(!saved.matches(draft));
                reset.setAlpha(reset.isEnabled() ? 1f : .45f);
                sample.paintGeometry();
            }
        });
        row.addView(slider, new LinearLayout.LayoutParams(0, dp(48), 1f));
        messageEditor.addView(row, params);
    }

    private void showGeometry(int axis) {
        String label = optionNames.get(axis + 2) + "   " + draft.geometry(axis) + " dp";
        options[axis + 2].setText(label);
        geometry[axis].setContentDescription(label);
    }

    private int selection(int id) {
        switch (id) {
            case 0: return draft.density;
            case 1: return draft.shape;
            case 2: return draft.inBubble;
            case 3: return draft.outBubble;
            case 4: return draft.spacing;
            case 5: return draft.mini ? 1 : 0;
            case 6: return draft.navigation;
            case 7: return draft.clock;
            case 8: return draft.previewSize;
            case 9: return draft.rowGap;
            case 10: return draft.navIcons;
            default: return draft.glassMode;
        }
    }

    private void editTabs() {
        if (!valid()) return;
        String[] names = {host.tr("Чаты", "Chats"), host.tr("Контакты / Новости", "Contacts / News"),
                host.tr("Настройки / Звонки", "Settings / Calls"), host.tr("Профиль", "Profile")};
        int[] order = VentryStyle.tabSlots(draft.navOrder);
        AlertDialog.Builder builder = new AlertDialog.Builder(host.getParentActivity());
        Context themed = builder.getContext();
        LinearLayout list = new LinearLayout(themed);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPaddingRelative(dp(20), dp(12), dp(12), dp(8));
        TextView[] titles = new TextView[4];
        Button[][] arrows = new Button[4][2];
        Runnable display = () -> {
            for (int i = 0; i < order.length; i++) {
                String name = names[order[i]];
                titles[i].setText((i + 1) + "   " + name);
                arrows[i][0].setContentDescription(host.tr("Переместить выше, ", "Move up, ") + name);
                arrows[i][1].setContentDescription(host.tr("Переместить ниже, ", "Move down, ") + name);
            }
        };
        for (int i = 0; i < order.length; i++) {
            LinearLayout row = new LinearLayout(themed);
            row.setGravity(Gravity.CENTER_VERTICAL);
            titles[i] = new TextView(themed);
            titles[i].setTextSize(15);
            row.addView(titles[i], new LinearLayout.LayoutParams(0, -2, 1));
            for (int j = 0; j < 2; j++) {
                int from = i, to = i + (j == 0 ? -1 : 1);
                Button arrow = arrows[i][j] = new Button(themed, null, android.R.attr.borderlessButtonStyle);
                arrow.setTag("studio-tab-" + i + "-" + j);
                arrow.setText(j == 0 ? "↑" : "↓");
                arrow.setTextSize(21);
                arrow.setPadding(0, 0, 0, 0);
                if (to < 0 || to >= order.length) arrow.setVisibility(View.INVISIBLE);
                arrow.setOnClickListener(v -> {
                    if (!valid() || to < 0 || to >= order.length) return;
                    int moving = order[from];
                    order[from] = order[to];
                    order[to] = moving;
                    display.run();
                    arrows[to][to > from ? 0 : 1].announceForAccessibility(titles[to].getText());
                });
                row.addView(arrow, new LinearLayout.LayoutParams(dp(48), dp(48)));
            }
            list.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
        display.run();
        android.widget.ScrollView scroll = new android.widget.ScrollView(themed);
        scroll.addView(list);
        host.showDialog(builder
                .setTitle(host.tr("Порядок вкладок", "Tab order"))
                .setView(scroll)
                .setPositiveButton(host.tr("Готово", "Done"), (d,w) -> setOrder(VentryStyle.tabCode(order)))
                .setNeutralButton(host.tr("Сбросить", "Reset"), (d,w) -> setOrder(0))
                .setNegativeButton(android.R.string.cancel, null).create());
    }

    private void setOrder(int code) {
        if (!valid()) return;
        draft.navOrder = code;
        update(draft);
        sample.pulse();
    }

    private String tintTitle(int target) {
        switch (target) {
            case 0: return host.tr("Фон входящих", "Incoming color");
            case 1: return host.tr("Фон исходящих", "Outgoing color");
            case 2: return host.tr("Цвет вкладки", "Tab accent");
            default: return host.tr("Свой цвет", "Custom accent");
        }
    }

    private int tintValue(int target) {
        return target == 0 ? draft.inTint : target == 1 ? draft.outTint : target == 2 ? draft.navTint : draft.hex;
    }

    private void setTint(int target, int value) {
        if (target == 0) draft.inTint = value;
        else if (target == 1) draft.outTint = value;
        else if (target == 2) draft.navTint = value;
        else draft.hex = value;
        update(draft);
        sample.requestRectangleOnScreen(new android.graphics.Rect(0, 0, sample.getWidth(), sample.getHeight()));
    }

    private void pickHex(int target) {
        if (!valid()) return;
        Activity owner = host.getParentActivity();
        EditText code = new EditText(owner);
        code.setSingleLine(true);
        code.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        code.setHint("#365FFC");
        code.setFilters(new InputFilter[]{new InputFilter.LengthFilter(12)});
        int selected = tintValue(target);
        code.setText(selected < 0 ? "" : "#" + VentryStudioData.hexLabel(selected));
        code.setSelectAllOnFocus(true);
        code.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        LinearLayout wrap = new LinearLayout(owner);
        wrap.setPadding(dp(20), 0, dp(20), 0);
        wrap.addView(code, new LinearLayout.LayoutParams(-1, -2));
        AlertDialog picker = new AlertDialog.Builder(owner)
                .setTitle(tintTitle(target))
                .setMessage(host.tr("Введите HEX. Яркость подстроится под светлую и тёмную темы.",
                        "Enter a HEX color. Brightness adapts to light and dark surfaces."))
                .setView(wrap)
                .setPositiveButton(host.tr("Посмотреть", "Preview"), null)
                .setNegativeButton(android.R.string.cancel, null)
                .setNeutralButton(host.tr("Сбросить", "Reset"), (d, w) -> {
                    if (valid()) setTint(target, -1);
                }).create();
        picker.setOnShowListener(d -> picker.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (!valid()) return;
            int value = VentryStudioData.parseHex(code.getText().toString());
            if (value < 0) {
                code.setError(host.tr("Укажите 6 символов от 0 до 9 и от A до F", "Enter 6 digits from 0–9 and A–F"));
                return;
            }
            setTint(target, value);
            picker.dismiss();
        }));
        code.setOnEditorActionListener((v, action, event) -> {
            if (action != android.view.inputmethod.EditorInfo.IME_ACTION_DONE || !picker.isShowing()) return false;
            picker.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            return true;
        });
        if (picker.getWindow() != null) picker.getWindow().setSoftInputMode(
                android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        code.requestFocus();
        host.showDialog(picker);
    }

    private void range(int start, int end, boolean show) {
        for (int i = start; i < end; i++) page.getChildAt(i).setVisibility(show ? View.VISIBLE : View.GONE);
    }

    private void showOptions(int scene) {
        if (avatarHint == null) return;
        if (extrasEnd > 0) {
            host.studioScene = scene;
            range(themeStart, listStart, scene == 3);
            range(listStart, dialogStart, scene == 0);
            range(dialogStart, profileStart, scene == 1);
            range(profileStart, extrasEnd, scene == 2);
        }
        rail.setVisibility(scene == 3 ? View.VISIBLE : View.GONE);
        colors.setVisibility(scene == 3 ? View.VISIBLE : View.GONE);
        for (int i = 0; i < sliders.length; i++) {
            int visible = scene == (i == 2 ? 0 : 3) ? View.VISIBLE : View.GONE;
            sliders[i].setVisibility(visible);
            labels[i].setVisibility(visible);
        }
        messageEditor.setVisibility(scene == 1 ? View.VISIBLE : View.GONE);
        glassHint.setVisibility(scene == 0 && draft.glassMode != 2 ? View.VISIBLE : View.GONE);
        tabOrder.setVisibility(scene == 0 ? View.VISIBLE : View.GONE);
        for (int i = 0; i < options.length; i++) {
            boolean visible = (i == 6 || i < 2 || i >= 8) ? scene == 0 : i == 5 ? scene == 2 : scene == 1;
            options[i].setVisibility(visible ? View.VISIBLE : View.GONE);
        }
        for (int i = 0; i < tints.length; i++) {
            tints[i].setVisibility((i == 2 ? scene == 0 : scene == 1) ? View.VISIBLE : View.GONE);
        }
        String hint = scene == 0 && draft.density != 0
                ? host.tr("Под именем видно последнее сообщение или статус набора. Аватар до ", "Rows show the last message or typing status. Avatars up to ")
                        + (draft.density == 1 ? "44" : "40") + " dp."
                : scene == 2 ? host.tr("Свой цвет профиля в Telegram имеет приоритет.", "Your Telegram profile color takes priority.")
                : "";
        avatarHint.setText(hint);
        avatarHint.setVisibility(hint.isEmpty() ? View.GONE : View.VISIBLE);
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

    private void readAccent() {
        dayAccent = VentryStyle.readableAccent(draft.hex, false, draft.accent);
        nightAccent = VentryStyle.readableAccent(draft.hex, true, draft.accent);
    }

    private void update(VentryStudioData value) {
        draft = value;
        readAccent();
        int accent = dark ? nightAccent : dayAccent;
        glassHint.setTextColor(color(VentryStyle.MUTED));
        glassHint.setText(draft.glassMode == 0
                ? host.tr("Эффект зависит от поддержки Android и настроек Telegram. В лёгком режиме фон сплошной.",
                          "The effect depends on Android support and Telegram settings. Lite mode uses a solid background.")
                : host.tr("Размытие зависит от настроек Telegram. В лёгком режиме фон сплошной.",
                          "Blur follows Telegram settings. Lite mode uses a solid background."));
        tabOrder.setText(host.tr("Порядок вкладок", "Tab order") + "   ·   "
                + (draft.navOrder == 0 ? host.tr("Авто", "Auto") : host.tr("Свой", "Custom")));
        tabOrder.setTextColor(accent);
        tabOrder.setBackground(new RippleDrawable(ColorStateList.valueOf(0x308996aa),
                shape(color(VentryStyle.SURFACE), 14), null));
        hexButton.setBackground(new RippleDrawable(ColorStateList.valueOf(0x308996aa), shape(
                draft.hex == -1 ? color(VentryStyle.SURFACE) : accent, 15), null));
        hexButton.setTextColor(draft.hex < 0 ? accent : dark ? 0xff09101e : Color.WHITE);
        hexButton.setSelected(draft.hex >= 0);
        hexButton.setContentDescription(host.tr("Свой цвет HEX ", "Custom HEX color ") + draft.hexLabel());
        for (int i = 0; i < options.length; i++) {
            Button button = options[i];
            if (i >= 2 && i <= 4) {
                SeekBar slider = geometry[i - 2];
                slider.setProgress(draft.geometry(i - 2));
                slider.setProgressTintList(ColorStateList.valueOf(accent));
                slider.setThumbTintList(ColorStateList.valueOf(accent));
                showGeometry(i - 2);
            } else {
                button.setText(optionNames.get(i) + "   ·   " + choices.get(i)[selection(i)]);
            }
            button.setTextColor(accent);
            button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x308996aa),
                    shape(color(VentryStyle.SURFACE), 14), null));
        }
        for (int i = 0; i < tints.length; i++) {
            int rgb = tintValue(i);
            Button button = tints[i];
            button.setText(tintTitle(i) + "   ·   " + (rgb < 0 ? host.tr("Авто", "Auto") : "#" + VentryStudioData.hexLabel(rgb)));
            button.setTextColor(color(VentryStyle.TEXT));
            button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x308996aa),
                    shape(color(VentryStyle.SURFACE), 14), null));
            GradientDrawable swatch = shape(rgb < 0 ? Color.TRANSPARENT : 0xff000000 | rgb, 6);
            swatch.setStroke(dp(1), rgb < 0 ? accent : 0x808996aa);
            swatch.setBounds(0, 0, dp(18), dp(18));
            button.setCompoundDrawablesRelative(swatch, null, null, null);
        }
        showOptions(sample.scene);
        for (int i = 0; i < presets.length; i++) {
            boolean checked = draft.preset == i + 1;
            GradientDrawable bg = shape(VentryStyle.palette(i + 1, dark, VentryStyle.SURFACE, 100, draft.accent), 16);
            bg.setStroke(dp(checked ? 2 : 1), checked ? accent : 0x508996aa);
            presets[i].setSelected(checked);
            presets[i].setTextColor(VentryStyle.palette(i + 1, dark, VentryStyle.TEXT, 100, draft.accent));
            presets[i].setBackground(bg);
            accents[i].setText(draft.hex < 0 && i == draft.accent ? "✓" : "");
            ((View) accents[i].getParent()).setSelected(draft.hex < 0 && i == draft.accent);
        }
        for (int i = 0; i < sliders.length; i++) {
            SeekBar s = sliders[i];
            s.setProgress(draft.values[i] - VentryStudioData.MIN[i]);
            ColorStateList tint = ColorStateList.valueOf(accent);
            s.setProgressTintList(tint);
            s.setThumbTintList(tint);
            showValue(i);
        }
        heading.setText(VentryStudioData.NAMES[draft.preset - 1]);
        heading.setTextColor(color(VentryStyle.TEXT));
        apply.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33ffffff),
                shape(dayAccent, 16), null));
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
        return VentryStyle.tintedPalette(draft.preset, dark, role, draft.values[1], dayAccent);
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
        private final LinearLayout navigation = new LinearLayout(context), profileActions = new LinearLayout(context);
        private int shownOrder = -1, shownIcons = -1;
        private final LinearLayout[] navItems = new LinearLayout[4], profileItems = new LinearLayout[3];
        private final VoiceWave wave = new VoiceWave();
        private final String sender = host.tr("Мира", "Mira");
        private final String question = host.tr("В семь у метро?", "Metro at seven?");
        private final Button themeTab = previewButton(host.tr("Тема", "Theme"), "studio-show-theme");
        private final Button chats = previewButton(host.tr("Чаты", "Chats"), "studio-show-list");
        private final Button dialog = previewButton(host.tr("Диалог", "Chat"), "studio-show-chat");
        private final Button profileTab = previewButton(host.tr("Профиль", "Profile"), "studio-show-profile");
        private final Button night = previewButton("", "studio-night");
        private final GradientDrawable themeFill = tabFill(themeTab);
        private final GradientDrawable chatsFill = tabFill(chats), dialogFill = tabFill(dialog), profileFill = tabFill(profileTab);
        private boolean previewDark = dark;
        private final LinearLayout list = column(), chat = column();
        private final LinearLayout incoming = column(), outgoing = column();
        private final LinearLayout profile = column();
        private final TextView[] avatars = new TextView[4];
        private final TextView[] snippets = new TextView[2];
        private final TextView profileName = text(host.tr("Мира", "Mira"), 19, true);
        private final TextView profileStatus = text(host.tr("в сети", "online"), 13, false);
        private final TextView input = text(host.tr("Сообщение", "Message"), 14, false);
        private final TextView voice = text("▶  0:08", 12, true);
        private final TextView received = stamp("18:36");
        private final TextView delivery = stamp("18:37  ✓✓");
        private final FrameLayout profilePortrait = portrait(3, sender);
        private final TextView badge = text("2", 13, true);
        private final View divider = new View(context), line = new View(context);
        private final List<TextView> primary = new ArrayList<>();
        private final List<TextView> secondary = new ArrayList<>();
        private final List<TextView> tinted = new ArrayList<>();
        private int scene;

        Preview() {
            super(VentryStudio.this.context);
            setOrientation(VERTICAL);
            setTag("studio-preview");
            setPadding(dp(8), dp(6), dp(8), dp(8));
            LinearLayout tabs = new LinearLayout(context);
            tabs.addView(themeTab, new LayoutParams(0, -2, 1));
            tabs.addView(chats, new LayoutParams(0, -2, 1));
            tabs.addView(dialog, new LayoutParams(0, -2, 1));
            tabs.addView(profileTab, new LayoutParams(0, -2, 1));
            for (Button tab : new Button[]{themeTab, chats, dialog, profileTab, night}) {
                tab.setMinWidth(0);
                tab.setMinimumWidth(0);
                tab.setPadding(dp(4), dp(6), dp(4), dp(6));
                tab.setTextSize(14);
                if (android.os.Build.VERSION.SDK_INT >= 26 && tab != night) {
                    tab.setMaxLines(1);
                    tab.setAutoSizeTextTypeUniformWithConfiguration(11, 14, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
                }
            }
            night.setMinWidth(dp(64));
            night.setBackground(new RippleDrawable(ColorStateList.valueOf(0x308996aa), null, shape(Color.WHITE, 14)));
            tabs.setBaselineAligned(false);
            night.setOnClickListener(v -> {
                previewDark = !previewDark;
                describeLighting();
                refresh();
            });
            themeTab.setOnClickListener(v -> select(3));
            chats.setOnClickListener(v -> select(0));
            dialog.setOnClickListener(v -> select(1));
            profileTab.setOnClickListener(v -> select(2));
            addView(tabs, new LayoutParams(-1, -2));

            list.setTag("studio-list");
            list.addView(contact(0, sender, question, "18:36"));
            LayoutParams inset = new LayoutParams(-1, 1);
            inset.setMarginStart(dp(73));
            inset.setMarginEnd(dp(12));
            list.addView(divider, inset);
            list.addView(contact(1, host.tr("Путешествия", "Travel"), host.tr("Альбом из 6 фото", "Album of 6 photos"), "17:14"));

            navigation.setTag("studio-navigation");
            navigation.setBaselineAligned(false);
            item(navigation, navItems, 0, R.drawable.msg_discussion, host.tr("Чаты", "Chats"));
            item(navigation, navItems, 1, R.drawable.msg_contacts, host.tr("Контакты", "Contacts"));
            item(navigation, navItems, 2, R.drawable.msg_settings, host.tr("Настройки", "Settings"));
            item(navigation, navItems, 3, R.drawable.msg_contact, host.tr("Профиль", "Profile"));
            LayoutParams navParams = new LayoutParams(-1, -2);
            navParams.setMargins(dp(6), dp(12), dp(6), dp(8));
            list.addView(navigation, navParams);

            chat.setTag("studio-chat");
            incoming.setTag("studio-incoming");
            outgoing.setTag("studio-outgoing");
            LinearLayout first = new LinearLayout(context);
            first.setGravity(Gravity.BOTTOM);
            first.addView(portrait(2, sender));
            incoming.setPadding(dp(13), dp(8), dp(13), dp(8));
            incoming.addView(copy(sender, 14, true, tinted));
            incoming.addView(copy(question, 15, false, primary));
            incoming.addView(received);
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
            voice.setPaddingRelative(dp(8), dp(4), dp(8), dp(4));
            voice.setContentDescription(host.tr("Голосовое сообщение, 8 секунд", "Voice message, 8 seconds"));
            wave.setBounds(0, 0, dp(56), dp(16));
            voice.setCompoundDrawablePadding(dp(6));
            voice.setCompoundDrawablesRelative(null, null, wave, null);
            outgoing.addView(voice, new LayoutParams(-2, -2));
            delivery.setContentDescription(host.tr("18:37, прочитано", "18:37, read"));
            outgoing.addView(delivery);
            LayoutParams last = new LayoutParams(-2, -2);
            last.gravity = Gravity.END;
            last.topMargin = dp(6);
            chat.addView(outgoing, last);
            input.setPaddingRelative(dp(12), dp(9), dp(12), dp(9));
            input.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            input.setCompoundDrawablePadding(dp(9));
            input.setCompoundDrawablesRelative(icon(R.drawable.input_smile), null, icon(R.drawable.input_mic), null);
            LayoutParams composer = new LayoutParams(-1, -2);
            composer.topMargin = dp(8);
            chat.addView(input, composer);

            profile.setTag("studio-profile");
            profile.setGravity(Gravity.CENTER_HORIZONTAL);
            profile.setPadding(dp(8), dp(10), dp(8), dp(10));
            profile.addView(profilePortrait, new LayoutParams(dp(84), dp(84)));
            profileName.setPadding(0, dp(5), 0, 0);
            profile.addView(profileName, new LayoutParams(-2, -2));
            profileStatus.setPadding(0, dp(3), 0, dp(14));
            profile.addView(profileStatus, new LayoutParams(-2, -2));
            profileActions.setBaselineAligned(false);
            item(profileActions, profileItems, 0, R.drawable.msg_camera, host.tr("Фото", "Photo"));
            item(profileActions, profileItems, 1, R.drawable.msg_edit, host.tr("Изменить", "Edit"));
            item(profileActions, profileItems, 2, R.drawable.msg_settings, host.tr("Настройки", "Settings"));
            profile.addView(profileActions, new LayoutParams(-1, -2));

            // INVISIBLE keeps the stage stable when changing the preview or adjusting the avatar.
            FrameLayout stage = new FrameLayout(context);
            stage.addView(list, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL));
            stage.addView(chat, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL));
            stage.addView(profile, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL));
            LayoutParams sceneParams = new LayoutParams(-1, -2);
            sceneParams.topMargin = dp(7);
            addView(stage, sceneParams);
            describeLighting();
            select(0);
        }

        private Drawable icon(int res) {
            Drawable drawable = context.getDrawable(res).mutate();
            drawable.setBounds(0, 0, dp(19), dp(19));
            return drawable;
        }

        private void item(LinearLayout panel, LinearLayout[] items, int i, int res, String title) {
            LinearLayout cell = items[i] = column();
            cell.setGravity(Gravity.CENTER);
            cell.setMinimumHeight(dp(48));
            cell.setPadding(0, dp(5), 0, dp(5));
            cell.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            ImageView image = new ImageView(context);
            image.setImageDrawable(icon(res));
            cell.addView(image, new LayoutParams(dp(19), dp(19)));
            TextView label = text(title, 10, true);
            label.setMaxLines(1);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            label.setIncludeFontPadding(false);
            label.setPadding(0, dp(2), 0, 0);
            cell.addView(label, new LayoutParams(-2, -2));
            panel.addView(cell, new LayoutParams(0, -2, 1));
        }

        private void paintItem(LinearLayout cell, boolean labels, int color, int tint, int radius) {
            ImageView image = (ImageView) cell.getChildAt(0);
            TextView label = (TextView) cell.getChildAt(1);
            image.setColorFilter(color);
            label.setVisibility(labels ? VISIBLE : GONE);
            label.setTextColor(color);
            paint(cell, tint, radius);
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

        private TextView stamp(String time) {
            TextView label = text(time, 12, false);
            label.setIncludeFontPadding(false);
            label.setGravity(Gravity.END);
            label.setPadding(0, dp(2), dp(1), 0);
            label.setSingleLine(true);
            label.setMinWidth((int) Math.ceil(label.getPaint().measureText(time)) + dp(5));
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
            TextView detail = snippets[id] = copy(message, 14, false, id == 0 ? secondary : tinted);
            detail.setTag("studio-snippet-" + id);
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
            TextView timestamp = stamp(time);
            (id == 0 ? tinted : secondary).add(timestamp);
            meta.addView(timestamp, new LayoutParams(-2, -2));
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

        private void select(int selected) {
            View enter = selected == 1 ? chat : selected == 2 ? profile : list;
            if (scene != selected && isAttachedToWindow()) {
                enter.animate().cancel();
                enter.setAlpha(1f);
                enter.setTranslationY(0);
                if (animate && draft.values[3] != 0) {
                    enter.setAlpha(.55f);
                    enter.setTranslationY(dp(5));
                    enter.animate().alpha(1f).translationY(0)
                            .setDuration(Math.round(1.7f * draft.values[3]))
                            .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
                }
            }
            scene = selected;
            themeTab.setSelected(selected == 3);
            list.setVisibility(selected == 0 || selected == 3 ? VISIBLE : INVISIBLE);
            chat.setVisibility(selected == 1 ? VISIBLE : INVISIBLE);
            profile.setVisibility(selected == 2 ? VISIBLE : INVISIBLE);
            chats.setSelected(selected == 0);
            dialog.setSelected(selected == 1);
            profileTab.setSelected(selected == 2);
            showOptions(scene);
            refresh();
        }

        private int tone(int role) {
            if (active.black && previewDark && role == VentryStyle.BACKDROP) return Color.BLACK;
            return VentryStyle.tintedPalette(draft.preset, previewDark, role, draft.values[1], dayAccent);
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

        // Geometry scrubbing does not rebind the hidden list, icons, avatar or text paints.
        void paintGeometry() {
            if (incoming.getBackground() instanceof GradientDrawable left) left.setCornerRadius(dp(draft.inBubble));
            if (outgoing.getBackground() instanceof GradientDrawable right) right.setCornerRadius(dp(draft.outBubble));
            setGap();
        }

        private void setGap() {
            LayoutParams gap = (LayoutParams) outgoing.getLayoutParams();
            int margin = dp(6 + draft.spacing);
            if (gap.topMargin != margin) {
                gap.topMargin = margin;
                outgoing.setLayoutParams(gap);
            }
        }

        void refresh() {
            int accent = previewDark ? nightAccent : dayAccent;
            int surface = tone(VentryStyle.SURFACE), ink = tone(VentryStyle.TEXT);
            int radius = draft.values[0], size = dp(VentryStyle.avatarFor(draft.values[2], draft.density));
            paint(this, tone(VentryStyle.BACKDROP), radius + 6);
            themeTab.setTextColor(scene == 3 ? accent : ink);
            themeFill.setColor(scene == 3 ? surface : Color.TRANSPARENT);
            chats.setTextColor(scene == 0 ? accent : ink);
            dialog.setTextColor(scene == 1 ? accent : ink);
            profileTab.setTextColor(scene == 2 ? accent : ink);
            chatsFill.setColor(scene == 0 ? surface : Color.TRANSPARENT);
            dialogFill.setColor(scene == 1 ? surface : Color.TRANSPARENT);
            profileFill.setColor(scene == 2 ? surface : Color.TRANSPARENT);
            night.setTextColor(dark ? nightAccent : dayAccent);
            for (TextView label : primary) label.setTextColor(ink);
            for (TextView label : secondary) label.setTextColor(tone(VentryStyle.MUTED));
            for (TextView label : tinted) label.setTextColor(accent);
            for (int i = 0; i < avatars.length; i++) {
                TextView avatar = avatars[i];
                int index = i == 1 ? (draft.accent + 2) % VentryStyle.DAY.length : draft.accent;
                int avatarInk = i == 1 ? VentryStyle.DAY[index] : dayAccent;
                int diameter = i == 3 ? dp(draft.mini ? 62 : 84) : i == 2 ? dp(40) : size;
                paint(avatar, avatarInk, i == 3 && draft.shape == 1 ? 42 : i == 2 ? 20 : VentryStyle.avatarRadius(draft.shape, radius));
                if (avatar.getLayoutParams().width != diameter)
                    avatar.setLayoutParams(new FrameLayout.LayoutParams(diameter, diameter, Gravity.CENTER));
            }
            for (int i = 0; i < 2; i++) {
                LinearLayout row = (LinearLayout) ((View) avatars[i].getParent()).getParent();
                snippets[i].setTextSize(draft.previewSize == 0 ? 14 : 13 + draft.previewSize);
                int inset = dp(draft.density == 0 ? 7 : draft.density == 1 ? 4 : 2);
                row.setPaddingRelative(dp(8), inset, dp(12), inset + dp(draft.rowGap));
                View portrait = (View) avatars[i].getParent();
                int rowSize = dp(draft.density == 0 ? 56 : draft.density == 1 ? 52 : 50);
                if (portrait.getLayoutParams().height != rowSize)
                    portrait.setLayoutParams(new LayoutParams(dp(56), rowSize));
            }
            paint(list, surface, radius);
            divider.setBackgroundColor((ink & 0x00ffffff) | 0x20000000);
            paint(badge, accent, 24);
            badge.setTextColor(previewDark ? 0xff09101e : Color.WHITE);
            boolean amoled = previewDark && active.usesBlack(draft.preset);
            paint(incoming, VentryStyle.readableTint(draft.inTint, previewDark,
                    amoled ? VentryStyle.AMOLED_IN : surface), draft.inBubble);
            paint(line, accent, 2);
            paint(outgoing, VentryStyle.readableTint(draft.outTint, previewDark, amoled ? VentryStyle.AMOLED_OUT :
                    VentryStudioData.outgoing(surface, accent, previewDark)), draft.outBubble);
            setGap();
            int clock = draft.clock == 2 ? ink : draft.clock == 1 ? accent :
                    amoled ? VentryStyle.AMOLED_MUTED : tone(VentryStyle.MUTED);
            received.setTextColor(clock);
            if (delivery.getCurrentTextColor() != clock || !Integer.valueOf(accent).equals(delivery.getTag())) {
                delivery.setTextColor(clock);
                android.text.SpannableString time = new android.text.SpannableString("18:37  ✓✓");
                time.setSpan(new android.text.style.ForegroundColorSpan(draft.clock == 2 ? ink : accent),
                        7, time.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                delivery.setText(time);
                delivery.setTag(accent);
            }
            input.setTextColor(tone(VentryStyle.MUTED));
            if (android.os.Build.VERSION.SDK_INT >= 23) {
                input.setCompoundDrawableTintList(ColorStateList.valueOf(tone(VentryStyle.MUTED)));
            } else {
                for (Drawable icon : input.getCompoundDrawablesRelative()) if (icon != null) icon.setTint(tone(VentryStyle.MUTED));
            }
            paint(input, surface, 18);
            voice.setTextColor(accent);
            wave.setTint(accent);
            paint(voice, surface, 12);
            paint(profile, surface, radius);
            profileName.setTextColor(ink);
            profileStatus.setTextColor(tone(VentryStyle.MUTED));
            paint(profileActions, VentryStudioData.outgoing(surface, accent, previewDark), Math.min(17, radius));
            if (shownOrder != draft.navOrder) {
                for (int index : VentryStyle.tabSlots(draft.navOrder)) {
                    navigation.bringChildToFront(navItems[index]);
                }
                shownOrder = draft.navOrder;
            }
            if (shownIcons != draft.navIcons) {
                int[] glyphs = {VentryTabIcon.CHATS, VentryTabIcon.CONTACTS, VentryTabIcon.SETTINGS};
                int[] nativeIcons = {R.drawable.msg_discussion, R.drawable.msg_contacts, R.drawable.msg_settings};
                for (int i = 0; i < glyphs.length; i++) {
                    ImageView image = (ImageView) navItems[i].getChildAt(0);
                    image.setImageDrawable(draft.navIcons == 1 ? new VentryTabIcon(glyphs[i]) : icon(nativeIcons[i]));
                }
                shownIcons = draft.navIcons;
            }
            int navColor = draft.navTint == -1 ? accent : VentryStyle.readableAccent(draft.navTint, previewDark, draft.accent);
            int highlight = VentryStudioData.outgoing(surface, navColor, previewDark);
            // The local sample does not capture an actual conversation for its backdrop.
            int bar = draft.glassMode == 2 ? surface : tone(VentryStyle.BACKDROP);
            paint(navigation, bar, 24);
            ((GradientDrawable) navigation.getBackground()).setStroke(dp(1),
                    draft.glassMode == 0 ? (navColor & 0x00ffffff) | 0x55000000 : Color.TRANSPARENT);
            for (LinearLayout item : profileItems) paintItem(item, true, ink, Color.TRANSPARENT, 0);
            for (int i = 0; i < navItems.length; i++) {
                boolean show = draft.navigation == 0 || draft.navigation == 2 && i == 0;
                paintItem(navItems[i], show, i == 0 ? navColor : ink, i == 0 ? highlight : Color.TRANSPARENT, radius);
            }
            int h = dp(draft.mini ? 62 : 84);
            if (profilePortrait.getLayoutParams().height != h)
                profilePortrait.setLayoutParams(new LayoutParams(dp(84), h));
        }

        void pulse() {
            View target = scene == 2 ? profilePortrait : scene == 1 ? outgoing : badge;
            target.animate().cancel();
            target.setScaleX(1f);
            target.setScaleY(1f);
            if (!animate || draft.values[3] == 0) return;
            float from = scene == 0 ? .72f : .94f;
            target.setScaleX(from);
            target.setScaleY(from);
            target.animate().scaleX(1f).scaleY(1f).setDuration(draft.values[3] * 3L).start();
        }
    }

    private static final class VoiceWave extends Drawable {
        private static final int[] HEIGHTS = {5, 7, 11, 6, 12, 14, 8, 4, 8, 11, 9, 6, 10, 7, 4, 6};
        private final Paint bars = new Paint(Paint.ANTI_ALIAS_FLAG);

        VoiceWave() {
            bars.setStrokeCap(Paint.Cap.ROUND);
            bars.setStrokeWidth(dp(1.7f));
        }

        @Override public void draw(android.graphics.Canvas canvas) {
            float step = getBounds().width() / (float) HEIGHTS.length;
            float mid = getBounds().exactCenterY();
            for (int i = 0; i < HEIGHTS.length; i++) {
                float x = getBounds().left + step * (i + .5f);
                float half = dp(HEIGHTS[i]) / 2f;
                canvas.drawLine(x, mid - half, x, mid + half, bars);
            }
        }

        @Override public void setTint(int value) {
            if (bars.getColor() == value) return;
            bars.setColor(value);
            invalidateSelf();
        }
        @Override public void setAlpha(int alpha) { bars.setAlpha(alpha); invalidateSelf(); }
        @Override public void setColorFilter(android.graphics.ColorFilter f) { bars.setColorFilter(f); invalidateSelf(); }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    private void save(boolean disable) {
        if (!valid()) return;
        SharedPreferences prefs = VentrySettings.prefs(context, host.userId);
        SharedPreferences.Editor edit = prefs.edit();
        if (active.studio != 0 && (disable || !saved.matches(draft))) {
            edit.putString(PREVIOUS, new String(saved.encode(), StandardCharsets.US_ASCII));
        }
        if (disable) {
            edit.remove("studioGlassMode").remove("studioNavOrder").remove("studioNavIcons");
            edit.remove("studioInTint").remove("studioOutTint").remove("studioNavTint")
                    .remove("studioPreviewSize").remove("studioRowGap");
            edit.remove("studioHex").remove("studioShape").remove("studioTabs").remove("studioTight")
                    .remove("studioInBubble").remove("studioOutBubble").remove("studioSpacing").remove("studioProfileMini").remove("studioClock");
            edit.remove("studioPreset").remove("studioRadius").remove("studioOpacity")
                    .remove("studioAvatar").remove("studioMotion");
        } else {
            edit.putInt("studioPreset", draft.preset).putInt("v3Accent", draft.accent)
                    .putInt("studioRadius", draft.values[0]).putInt("studioOpacity", draft.values[1])
                    .putInt("studioAvatar", draft.values[2]).putInt("studioMotion", draft.values[3])
                    .putInt("studioHex", draft.hex).putInt("studioShape", draft.shape).putInt("studioTabs", draft.navigation)
                    .putBoolean("compactChatList", draft.density != 0).putInt("studioTight", draft.density == 2 ? 1 : 0)
                    .putInt("studioInBubble", draft.inBubble).putInt("studioOutBubble", draft.outBubble)
                    .putInt("studioSpacing", draft.spacing).putInt("studioProfileMini", draft.mini ? 1 : 0)
                    .putInt("studioClock", draft.clock)
                    .putInt("studioInTint", draft.inTint).putInt("studioOutTint", draft.outTint)
                    .putInt("studioNavTint", draft.navTint).putInt("studioPreviewSize", draft.previewSize)
                    .putInt("studioRowGap", draft.rowGap)
                    .putInt("studioGlassMode", draft.glassMode)
                    .putInt("studioNavOrder", draft.navOrder).putInt("studioNavIcons", draft.navIcons);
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

    static boolean onActivityResult(VentrySettingsActivity host, int code, int result, Intent data) {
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
                    imported.preparePreview(draft.density);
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
