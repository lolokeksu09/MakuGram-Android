/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.ventrygram;

import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.AlertDialog;

import java.util.ArrayList;
import java.util.LinkedHashSet;

import static org.telegram.messenger.AndroidUtilities.dp;

/** Keep the existing switches directly attached to the form for persistence and accessibility. */
final class VentryMenuGroups {
    private final TextView header;
    private final String title;
    private final ArrayList<CheckBox> items = new ArrayList<>();
    private boolean expanded;
    private final int accent, radius;
    private final String expandedLabel, collapsedLabel;
    private final Arrow arrow;
    private TextView batch;
    private boolean filtering;

    private static final class Arrow extends Drawable {
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);

        Arrow(int color) {
            stroke.setColor(color);
            stroke.setStrokeWidth(dp(2));
            stroke.setStrokeCap(Paint.Cap.ROUND);
            setBounds(0,0,dp(22),dp(22));
        }
        @Override public void draw(Canvas canvas) {
            int save = canvas.save();
            canvas.translate(getBounds().exactCenterX(),getBounds().exactCenterY());
            if (getLevel() != 0) canvas.rotate(180);
            canvas.drawLine(-dp(5),-dp(2),0,dp(3),stroke);
            canvas.drawLine(0,dp(3),dp(5),-dp(2),stroke);
            canvas.restoreToCount(save);
        }
        @Override protected boolean onLevelChange(int level) { invalidateSelf(); return true; }
        @Override public void setAlpha(int alpha) { stroke.setAlpha(alpha); invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter filter) { stroke.setColorFilter(filter); invalidateSelf(); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private VentryMenuGroups(VentrySettingsActivity host, TextView header) {
        this.header = header;
        this.title = header.getText().toString();
        accent = host.accent();
        radius = dp(VentryStyle.radius(host.getCurrentAccount(), 15));
        expandedLabel = host.tr("Развёрнуто", "Expanded");
        collapsedLabel = host.tr("Свёрнуто", "Collapsed");
        arrow = new Arrow(accent);
        header.setCompoundDrawablesRelative(null, null, arrow, null);
        header.setCompoundDrawablePadding(dp(6));
        header.setPaddingRelative(dp(15), dp(12), dp(14), dp(12));
        header.setMinHeight(dp(52));
        if (header.getLayoutParams() instanceof LinearLayout.LayoutParams lp) {
            lp.topMargin = dp(7);
            lp.bottomMargin = dp(3);
        }
        header.setFocusable(true);
        header.setOnClickListener(v -> { if (!filtering) show(!expanded); });
    }

    private void show(boolean open) {
        expanded = open;
        if (batch != null) batch.setVisibility(open ? View.VISIBLE : View.GONE);
        for (CheckBox item : items) item.setVisibility(open ? View.VISIBLE : View.GONE);
        header.setText(title + "  ·  " + items.size());
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(radius);
        bg.setColor((open ? 0x1e000000 : 0x0c000000) | (accent & 0x00ffffff));
        header.setBackground(new RippleDrawable(ColorStateList.valueOf(0x26000000 | (accent & 0x00ffffff)), bg, null));
        arrow.setLevel(open ? 1 : 0);
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            header.setStateDescription(open ? expandedLabel : collapsedLabel);
        }
        header.setSelected(open);
    }

    private static boolean hides(CheckBox item) {
        // The formatting priority setting is not a hidden action.
        return item.getTag() instanceof String key && !"promoteFormattingMenu".equals(key);
    }

    private int filter(SettingsCategorySearch.Query query, boolean onlyHidden) {
        filtering = onlyHidden || !query.text.isEmpty();
        header.setClickable(!filtering);
        if (!filtering) {
            header.setVisibility(View.VISIBLE);
            show(expanded);
            return items.size();
        }
        if (batch != null) batch.setVisibility(View.GONE);
        int matches = 0;
        String group = SettingsCategorySearch.normalize(title);
        for (CheckBox item : items) {
            boolean visible = (!onlyHidden || (hides(item) && item.isChecked()))
                    && (query.text.isEmpty() || query.rank(SettingsCategorySearch.normalize(item.getText().toString()), group) >= 0);
            item.setVisibility(visible ? View.VISIBLE : View.GONE);
            if (visible) matches++;
        }
        header.setVisibility(matches > 0 ? View.VISIBLE : View.GONE);
        header.setText(title + "  ·  " + matches);
        arrow.setLevel(1);
        if (android.os.Build.VERSION.SDK_INT >= 30) header.setStateDescription(expandedLabel);
        return matches;
    }

    static void bind(VentrySettingsActivity host, SharedPreferences prefs, int first, String tag, String label,
                     EditText query, CheckBox onlyHidden, TextView empty) {
        LinearLayout form = host.content;
        ArrayList<VentryMenuGroups> groups = new ArrayList<>();
        VentryMenuGroups target = null;
        for (int i = first; i < form.getChildCount(); i++) {
            View child = form.getChildAt(i);
            if ("menu-heading".equals(child.getTag())) {
                groups.add(new VentryMenuGroups(host, (TextView) child));
            } else if (child instanceof CheckBox option) {
                VentryMenuGroups group = groups.get(groups.size() - 1);
                group.items.add(option);
                if (target == null && (tag != null ? tag.equals(option.getTag())
                        : label != null && label.contentEquals(option.getText()))) target = group;
            }
        }
        if (groups.isEmpty()) return;
        if (target == null) target = groups.get(0);
        Runnable refresh = () -> {
            if (host.content != form) return;
            SettingsCategorySearch.Query parsed = new SettingsCategorySearch.Query(query.getText());
            int count = 0;
            for (VentryMenuGroups group : groups) count += group.filter(parsed, onlyHidden.isChecked());
            empty.setVisibility(count == 0 ? View.VISIBLE : View.GONE);
        };
        for (VentryMenuGroups group : groups) {
            if (group.items.size() > 1) {
                host.button(host.tr("Изменить всю группу", "Edit whole group"), () -> {
                    if (!valid(host, form) || group.filtering) return;
                    host.showDialog(new AlertDialog.Builder(host.getParentActivity())
                            .setTitle(group.title)
                            .setMessage(host.tr("Выберите, какие действия будут видны в этой группе.",
                                    "Choose which actions are visible in this group."))
                            .setPositiveButton(host.tr("Показать все", "Show all"),
                                    (d, w) -> change(host, form, prefs, group.items, false))
                            .setNegativeButton(host.tr("Скрыть все", "Hide all"),
                                    (d, w) -> change(host, form, prefs, group.items, true))
                            .create());
                });
                group.batch = (TextView) form.getChildAt(form.getChildCount() - 1);
                group.batch.setTag("menu-batch-" + groups.indexOf(group));
                form.removeView(group.batch);
                form.addView(group.batch, form.indexOfChild(group.header) + 1);
            }
            group.show(group == target);
            for (CheckBox option : group.items) option.setOnClickListener(v -> {
                host.feedback(v);
                if (onlyHidden.isChecked()) refresh.run();
            });
        }
        empty.setVisibility(View.GONE);
        onlyHidden.setOnCheckedChangeListener((v, checked) -> refresh.run());
        query.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { refresh.run(); }
            @Override public void afterTextChanged(android.text.Editable s) {}
        });
        host.button(host.tr("Вернуть все пункты", "Restore all menu items"), () -> {
            ArrayList<CheckBox> all = new ArrayList<>();
            for (VentryMenuGroups group : groups) all.addAll(group.items);
            change(host, form, prefs, all, false);
        });
    }

    private static void change(VentrySettingsActivity host, LinearLayout form, SharedPreferences prefs,
                               ArrayList<CheckBox> items, boolean hide) {
        if (!valid(host, form)) return;
        LinkedHashSet<String> keys = new LinkedHashSet<>();
        for (CheckBox item : items) {
            if (hides(item) && item.isChecked() != hide) keys.add((String) item.getTag());
        }
        if (keys.isEmpty()) {
            android.widget.Toast.makeText(form.getContext(), host.tr("Нет изменений",
                    "No changes"), android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        host.showDialog(new AlertDialog.Builder(host.getParentActivity())
                .setTitle(hide ? host.tr("Скрыть действия?", "Hide actions?") : host.tr("Показать действия?", "Show actions?"))
                .setMessage(host.tr("Количество изменений — ", "Number of changes — ") + keys.size())
                .setNegativeButton(host.tr("Отмена", "Cancel"), null)
                .setPositiveButton(host.tr("Применить", "Apply"), (d, w) -> {
                    if (!valid(host, form)) return;
                    SharedPreferences.Editor editor = prefs.edit();
                    LinkedHashSet<String> changedKeys = new LinkedHashSet<>();
                    for (String key : keys) {
                        if (prefs.getBoolean(key, false) == hide) continue;
                        if (hide) editor.putBoolean(key, true);
                        else editor.remove(key);
                        changedKeys.add(key);
                    }
                    if (changedKeys.isEmpty()) return;
                    editor.apply();
                    host.refreshV3();
                    LinearLayout changed = host.content;
                    changed.post(() -> {
                        if (!valid(host, changed)) return;
                        host.showDialog(new AlertDialog.Builder(host.getParentActivity())
                                .setTitle(host.tr("Меню обновлено", "Menu updated"))
                                .setPositiveButton(host.tr("Готово", "Done"), null)
                                .setNegativeButton(host.tr("Отменить", "Undo"), (dialog, which) -> {
                                    if (!valid(host, changed)) return;
                                    SharedPreferences.Editor undo = prefs.edit();
                                    for (String key : changedKeys) {
                                        if (hide && prefs.getBoolean(key, false)) undo.remove(key);
                                        if (!hide && !prefs.contains(key)) undo.putBoolean(key, true);
                                    }
                                    undo.apply();
                                    host.refreshV3();
                                }).create());
                    });
                }).create());
    }

    private static boolean valid(VentrySettingsActivity host, LinearLayout form) {
        return host.content == form && host.accountValid() && !host.isPaused()
                && host.getCurrentAccount() == UserConfig.selectedAccount && host.getParentActivity() != null;
    }
}
