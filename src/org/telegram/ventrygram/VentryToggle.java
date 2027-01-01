/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.ventrygram;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.Gravity;
import android.view.animation.DecelerateInterpolator;
import android.widget.CheckBox;
import android.widget.Switch;

/** A single accessible, full-row control. CheckBox owns the state and all input. */
final class VentryToggle extends CheckBox {
    private static final ArgbEvaluator COLORS = new ArgbEvaluator();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    private final int reserve;
    private final int accent;
    private final int offTrack;
    private final int onThumb, offThumb;
    boolean allowAnimation = true;
    private float progress;
    private ValueAnimator motion;

    VentryToggle(Context context, int accent, int surface) {
        super(context);
        this.accent = VentryStyle.toggleTrack(surface, accent, true);
        offTrack = VentryStyle.toggleTrack(surface, accent, false);
        onThumb = VentryStyle.toggleThumb(this.accent);
        offThumb = VentryStyle.toggleThumb(offTrack);
        density = getResources().getDisplayMetrics().density;
        reserve = Math.round(56 * density); // 44 dp track and 12 dp text gap
        setButtonDrawable(null);
        setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        progress = isChecked() ? 1f : 0f;
    }

    @Override public CharSequence getAccessibilityClassName() {
        return Switch.class.getName();
    }

    @Override public int getCompoundPaddingLeft() {
        return super.getCompoundPaddingLeft() + (getLayoutDirection() == LAYOUT_DIRECTION_RTL ? reserve : 0);
    }

    @Override public int getCompoundPaddingRight() {
        return super.getCompoundPaddingRight() + (getLayoutDirection() == LAYOUT_DIRECTION_RTL ? 0 : reserve);
    }

    @Override public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        setAlpha(enabled ? 1f : 0.55f);
    }

    @Override public void setChecked(boolean checked) {
        boolean before = isChecked();
        super.setChecked(checked);
        // A listener can reconcile a change synchronously, including reverting it.
        if (before == isChecked()) return;
        if (!allowAnimation || !isLaidOut() || !isShown()) {
            snap();
            return;
        }
        if (motion == null) {
            motion = new ValueAnimator();
            motion.setInterpolator(new DecelerateInterpolator(1.6f));
            motion.setDuration(190);
            motion.addUpdateListener(value -> {
                progress = (float) value.getAnimatedValue();
                invalidate();
            });
        }
        motion.cancel();
        motion.setFloatValues(progress, isChecked() ? 1f : 0f);
        motion.start();
    }

    private void snap() {
        if (motion != null) motion.cancel();
        progress = isChecked() ? 1f : 0f;
        invalidate();
    }

    @Override public void jumpDrawablesToCurrentState() {
        super.jumpDrawablesToCurrentState();
        snap();
    }

    @Override protected void onDetachedFromWindow() {
        snap();
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        float x = rtl ? getPaddingLeft() : getWidth() - getPaddingRight() - 44 * density;
        float y = getHeight() * .5f;
        float radius = 13 * density;
        float center = x + radius + (rtl ? 1f - progress : progress) * 18 * density;
        float thumb = (isPressed() ? 11.5f : 10.5f) * density;
        paint.setColor(progress <= 0f ? offTrack : progress >= 1f ? accent
                : (int) COLORS.evaluate(progress, offTrack, accent));
        canvas.drawRoundRect(x, y - radius, x + 44 * density, y + radius, radius, radius, paint);
        paint.setColor(0x23041a40);
        canvas.drawCircle(center, y + density, thumb, paint);
        paint.setColor(progress < .5f ? offThumb : onThumb);
        canvas.drawCircle(center, y, thumb, paint);
    }
}
