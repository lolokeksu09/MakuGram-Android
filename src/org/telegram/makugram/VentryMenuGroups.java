/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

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

    private VentryMenuGroups(MakuSettingsActivity host, TextView header) {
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
        header.setOnClickListener(v -> show(!expanded));
    }

    private void show(boolean open) {
        expanded = open;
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

    static void bind(MakuSettingsActivity host, SharedPreferences prefs, int first, String tag, String label) {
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
        for (VentryMenuGroups group : groups) group.show(group == target);
        host.button(host.tr("Вернуть все пункты", "Restore all menu items"), () -> {
            if (!valid(host, form)) return;
            LinkedHashSet<String> saved = new LinkedHashSet<>();
            for (VentryMenuGroups group : groups) {
                for (CheckBox item : group.items) {
                    if (item.isChecked() && item.getTag() instanceof String key) saved.add(key);
                }
            }
            if (saved.isEmpty()) {
                android.widget.Toast.makeText(form.getContext(), host.tr("Все пункты уже доступны",
                        "All items are already available"), android.widget.Toast.LENGTH_SHORT).show();
                return;
            }
            host.showDialog(new AlertDialog.Builder(host.getParentActivity())
                    .setTitle(host.tr("Восстановить меню?", "Restore menus?"))
                    .setMessage(host.tr("Изменятся только настройки этого экрана. Количество изменений — ",
                            "Only options on this page will change. Number of changes — ") + saved.size())
                    .setNegativeButton(host.tr("Отмена", "Cancel"), null)
                    .setPositiveButton(host.tr("Восстановить", "Restore"), (d, w) -> {
                        if (!valid(host, form)) return;
                        SharedPreferences.Editor editor = prefs.edit();
                        for (String key : saved) editor.remove(key);
                        editor.apply();
                        host.refreshV3();
                        LinearLayout changed = host.content;
                        changed.post(() -> {
                            if (!valid(host, changed)) return;
                            host.showDialog(new AlertDialog.Builder(host.getParentActivity())
                                    .setTitle(host.tr("Меню восстановлено", "Menus restored"))
                                    .setPositiveButton(host.tr("Готово", "Done"), null)
                                    .setNegativeButton(host.tr("Отменить", "Undo"), (dialog, which) -> {
                                        if (!valid(host, changed)) return;
                                        SharedPreferences.Editor undo = prefs.edit();
                                        for (String key : saved) if (!prefs.contains(key)) undo.putBoolean(key, true);
                                        undo.apply();
                                        host.refreshV3();
                                    }).create());
                        });
                    }).create());
        });
    }

    private static boolean valid(MakuSettingsActivity host, LinearLayout form) {
        return host.content == form && host.accountValid() && !host.isPaused()
                && host.getCurrentAccount() == UserConfig.selectedAccount && host.getParentActivity() != null;
    }
}
