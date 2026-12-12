/* MakuGram Android adaptation. SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.UserConfig;

/** Draw an opaque, non-identifying placeholder instead of the original avatar. */
public final class StreamerAvatar {
    private StreamerAvatar() {}
    private static final ThreadLocal<Paint> PAINT = ThreadLocal.withInitial(() -> {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(0xff77838e);
        return paint;
    });

    private static boolean enabled(int account) {
        return MakuSettings.streamerMode(ApplicationLoader.applicationContext,
                UserConfig.getInstance(account).getClientUserId());
    }

    public static boolean draw(Canvas canvas, int account, RectF bounds) {
        if (!enabled(account)) return false;
        if (bounds != null) placeholder(canvas, bounds.left, bounds.top, bounds.width(), bounds.height());
        return true;
    }

    public static boolean draw(Canvas canvas, int account, ImageReceiver receiver) {
        if (!enabled(account)) return false;
        if (receiver != null) placeholder(canvas, receiver.getImageX(), receiver.getImageY(),
                receiver.getImageWidth(), receiver.getImageHeight());
        return true;
    }

    /** View-local coordinates: do not depend on image receiver layout or decoded data. */
    public static boolean drawView(Canvas canvas, int account, int width, int height) {
        if (!enabled(account)) return false;
        placeholder(canvas, 0, 0, width, height);
        return true;
    }

    /** Expanded profile galleries need a full rectangular mask, not a circular avatar. */
    public static boolean drawGallery(Canvas canvas, int account, int width, int height) {
        if (!enabled(account)) return false;
        if (canvas != null && width > 0 && height > 0) {
            canvas.drawRect(0, 0, width, height, PAINT.get());
        }
        return true;
    }

    private static void placeholder(Canvas canvas, float x, float y, float width, float height) {
        if (canvas == null || !(width > 0) || !(height > 0)) return;
        canvas.drawOval(x, y, x + width, y + height, PAINT.get());
    }
}
