// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.ventrygram;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/** A single-stroke outline for each destination. The native tab animator drives the detail. */
public final class VentryTabIcon extends Drawable {
    public static final int CHATS = 0, NEWS = 1, CONTACTS = 2, SETTINGS = 3, CALLS = 4;
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path outline = new Path();
    private final int kind;

    public VentryTabIcon(int kind) {
        this.kind = kind;
        ink.setStrokeCap(Paint.Cap.ROUND);
        ink.setStrokeJoin(Paint.Join.ROUND);
        ink.setStyle(Paint.Style.STROKE);
        switch (kind) {
            case CHATS:
                outline.moveTo(6,17.1f);
                outline.cubicTo(.4f,12,3,3.8f,12.1f,3.8f);
                outline.cubicTo(24.4f,3.8f,24.3f,19.1f,12.1f,19.1f);
                outline.lineTo(10,18.9f);
                outline.lineTo(5,21);
                outline.close();
                break;
            case NEWS:
                outline.addRoundRect(3,3,21,21,4,4,Path.Direction.CW);
                outline.moveTo(7,8);
                outline.lineTo(17,8);
                outline.moveTo(7,16);
                outline.lineTo(12,16);
                break;
            case CONTACTS:
                outline.addCircle(10,8,4,Path.Direction.CW);
                outline.moveTo(3,20);
                outline.cubicTo(3,13,17,13,17,20);
                break;
            case SETTINGS:
                for (int i = 0; i < 6; i++) {
                    double a = i * Math.PI / 3;
                    float x = 12f + (float) Math.sin(a) * 10, y = 12f - (float) Math.cos(a) * 10;
                    if (i == 0) outline.moveTo(x,y);
                    else outline.lineTo(x,y);
                }
                outline.close();
                outline.addCircle(12,12,3.5f,Path.Direction.CW);
                break;
            case CALLS:
                outline.moveTo(3,6);
                outline.cubicTo(3,4,6,2,7,3);
                outline.lineTo(10,8);
                outline.lineTo(7.7f,10.4f);
                outline.quadTo(9,14,13.6f,16.3f);
                outline.lineTo(16,14);
                outline.lineTo(21,17);
                outline.cubicTo(22,18,20,21,18,21);
                outline.cubicTo(11,21,3,13,3,6);
                outline.close();
                break;
        }
    }

    /** Coordinates and selection factor come from the very same frame as the unread counter. */
    public void drawAt(Canvas canvas, float left, float top, float size, int color, float factor) {
        int save = canvas.save();
        canvas.translate(left, top);
        canvas.scale(size / 24f, size / 24f);
        ink.setColor(color);
        ink.setStrokeWidth(1.8f + .3f * factor);
        if (kind == SETTINGS) canvas.rotate(30f * factor, 12, 12);
        canvas.drawPath(outline, ink);
        switch (kind) {
            case CHATS:
                canvas.drawLine(8,10,11,12 + factor * 2,ink);
                canvas.drawLine(11,12 + factor * 2,16,10 - factor * 2,ink);
                break;
            case NEWS: canvas.drawLine(7,12,13 + 4 * factor,12,ink); break;
            case CONTACTS:
                canvas.drawLine(17,11,22,11,ink);
                canvas.drawLine(19.5f,8.5f,19.5f,13.5f,ink);
                canvas.drawCircle(19.5f,11,4.6f * factor,ink);
                break;
            case CALLS:
                canvas.drawArc(6,4,20,18,-90,36 + factor * 54,false,ink);
                break;
        }
        canvas.restoreToCount(save);
    }

    @Override public void draw(Canvas canvas) {
        Rect rect = getBounds();
        drawAt(canvas,rect.left,rect.top,rect.width(),ink.getColor(),kind == CHATS ? 1f : 0f);
    }
    @Override public void setAlpha(int alpha) { ink.setAlpha(alpha); invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter filter) { ink.setColorFilter(filter); invalidateSelf(); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
