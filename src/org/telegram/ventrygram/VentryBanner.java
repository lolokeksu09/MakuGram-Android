/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.ventrygram;

import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/** A folded ribbon at the trailing edge of the settings header. */
final class VentryBanner extends Drawable {
    private final boolean rtl;
    private final boolean dark;
    private final float radius = 22f * Resources.getSystem().getDisplayMetrics().density;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Path panel = new Path();
    private final Path descending = new Path();
    private final Path fold = new Path();
    private final Path ascending = new Path();
    private final Path edge = new Path();
    private Shader background;
    private final Shader blue;
    private final Shader shadow;
    private final Shader light;
    private final Shader glint;
    private float artWidth;

    VentryBanner(boolean rtl, boolean dark) {
        this.rtl = rtl;
        this.dark = dark;

        // Local 128 x 108 artboard. The two sides flow past the panel edges.
        descending.moveTo(-2, -4);
        descending.cubicTo(32, -4, 43, 9, 54, 29);
        descending.lineTo(82, 81);
        descending.quadTo(61, 110, 45, 80);
        descending.close();

        fold.moveTo(45, 80);
        fold.cubicTo(53, 65, 65, 51, 54, 29);
        fold.lineTo(82, 81);
        fold.quadTo(61, 110, 45, 80);
        fold.close();

        ascending.moveTo(45, 80);
        ascending.cubicTo(54, 96, 59, 76, 65, 61);
        ascending.lineTo(79, 26);
        ascending.cubicTo(87, 6, 97, -5, 134, -5);
        ascending.lineTo(89, 84);
        ascending.cubicTo(79, 104, 57, 103, 45, 80);
        ascending.close();

        edge.moveTo(74, 108);
        edge.cubicTo(96, 104, 101, 69, 132, 51);
        edge.lineTo(132, 112);
        edge.lineTo(74, 112);
        edge.close();

        blue = new LinearGradient(21, 12, 60, 76,
                dark ? 0xff1a358c : 0xff2e51d9, dark ? 0xff4495e7 : 0xff67ccff, Shader.TileMode.CLAMP);
        shadow = new LinearGradient(50, 49, 73, 72,
                dark ? 0xff254fa9 : 0xff3483fc, dark ? 0xff111e66 : 0xff152d9f, Shader.TileMode.CLAMP);
        light = new LinearGradient(107, 6, 65, 99,
                dark ? new int[]{0xff2762dc, 0xff57c4ff, 0xff304fc9}
                        : new int[]{0xff61b5ff, 0xffa0efff, 0xff4b89ff}, null, Shader.TileMode.CLAMP);
        glint = new LinearGradient(113, 48, 113, 111,
                0x0044afff, dark ? 0x662974ee : 0x8841bcff, Shader.TileMode.CLAMP);
    }

    @Override protected void onBoundsChange(Rect bounds) {
        panel.rewind();
        if (bounds.isEmpty()) return;
        int w = bounds.width(), h = bounds.height();
        panel.addRoundRect(0, 0, w, h, radius, radius, Path.Direction.CW);
        background = new LinearGradient(0, h, w, 0,
                dark ? new int[]{0xff111b3d, 0xff192e76, 0xff183c9e}
                        : new int[]{0xff142672, 0xff253fc0, 0xff205cff}, null, Shader.TileMode.CLAMP);
        artWidth = Math.min(w * 0.32f, h * 1.4f);
    }

    @Override public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        if (bounds.isEmpty()) return;
        int checkpoint = canvas.save();
        canvas.translate(rtl ? bounds.right : bounds.left, bounds.top);
        if (rtl) canvas.scale(-1, 1);
        draw(canvas, panel, background);
        canvas.clipPath(panel);
        canvas.translate(bounds.width() - artWidth, 0);
        canvas.scale(artWidth / 128f, bounds.height() / 108f);
        draw(canvas, edge, glint);
        draw(canvas, descending, blue);
        draw(canvas, fold, shadow);
        draw(canvas, ascending, light);
        canvas.restoreToCount(checkpoint);
    }

    private void draw(Canvas canvas, Path path, Shader fill) {
        paint.setShader(fill);
        canvas.drawPath(path, paint);
    }

    @Override public void getOutline(Outline outline) { outline.setRoundRect(getBounds(), radius); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    @Override public int getAlpha() { return paint.getAlpha(); }
    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
}
