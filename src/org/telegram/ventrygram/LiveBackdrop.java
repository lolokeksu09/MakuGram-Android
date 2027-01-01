/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.ventrygram;

import android.content.Context;
import android.graphics.ImageDecoder;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;
import android.media.MediaPlayer;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import java.io.File;

/** A muted decoder per visible chat. The original theme remains underneath at all times. */
public final class LiveBackdrop extends FrameLayout implements TextureView.SurfaceTextureListener {
    private final File file;
    private final LiveCrop crop;
    private final TextureView video;
    private final ImageView gif;
    private final View tint;
    private int w, h;
    private int generation;
    private MediaPlayer player;
    private Surface surface;
    private final Runnable error;
    boolean ready;
    private boolean keepPlayback;
    private int powerAccount = -1;
    private boolean powerPaused;
    private VentryPowerWatch powerWatch;
    private long clockStarted;
    private int clockOffset;

    boolean matches(File media, String value) {
        return file.equals(media) && crop.encode(file.getName()).equals(value) && getVisibility()!=GONE;
    }

    void keepPlayback(boolean enabled) {
        keepPlayback=enabled;
        if(!enabled)clockStarted=0;
    }

    void monitorPower(int account) {
        powerAccount = account;
    }

    private void updatePower() {
        if (!isAttachedToWindow()) return;
        boolean pause = VentryTools.lite(powerAccount);
        if (powerPaused == pause) return;
        powerPaused = pause;
        if (!ready) return;
        if (gif != null && gif.getDrawable() instanceof Animatable animation) {
            if (pause) animation.stop(); else animation.start();
        }
        if (player != null) {
            try {
                if (pause) player.pause(); else player.start();
            } catch (IllegalStateException unavailable) { release(); }
        }
    }

    LiveBackdrop(Context context, File file, LiveCrop crop, Runnable error) {
        super(context);
        this.file = file;
        this.crop = crop;
        this.error = error;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        if (file.getName().endsWith(".gif")) {
            video = null;
            gif = new ImageView(context);
            gif.setScaleType(ImageView.ScaleType.MATRIX);
            addView(gif, -1, -1);
        } else {
            gif = null;
            video = new TextureView(context);
            video.setOpaque(false);
            video.setSurfaceTextureListener(this);
            addView(video, -1, -1);
        }
        tint = new View(context);
        addView(tint, -1, -1);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (VentryTools.watchPower(powerAccount)) {
            powerWatch = new VentryPowerWatch(getContext().getApplicationContext(), this::updatePower);
            updatePower();
        }
        if (gif == null) return;
        final int request = ++generation;
        LiveWallpaper.IO.execute(() -> {
            Drawable decoded;
            try {
                decoded = ImageDecoder.decodeDrawable(ImageDecoder.createSource(file), (decoder, info, source) -> {
                    int largest = Math.max(info.getSize().getWidth(), info.getSize().getHeight());
                    if (largest > 1280) decoder.setTargetSampleSize((largest + 1279) / 1280);
                });
            } catch (Exception | OutOfMemoryError ex) { decoded = null; }
            final Drawable image = decoded;
            LiveWallpaper.MAIN.post(() -> {
                if (generation != request || !isAttachedToWindow()) return;
                if (image == null) { fail(); return; }
                w = image.getIntrinsicWidth();
                h = image.getIntrinsicHeight();
                gif.setImageDrawable(image);
                ready = true;
                transform();
                if (!powerPaused && image instanceof Animatable) ((Animatable)image).start();
            });
        });
    }

    void transform() {
        int width = getWidth(), height = getHeight();
        if (width <= 0 || height <= 0 || w <= 0 || h <= 0) return;
        float[] rect = crop.fit(width, height, w, h);
        Matrix matrix = new Matrix();
        matrix.setScale(rect[0] / (gif == null ? width : w), rect[1] / (gif == null ? height : h));
        matrix.postTranslate(rect[2], rect[3]);
        if (gif != null) gif.setImageMatrix(matrix);
        else video.setTransform(matrix);
        tint.setBackgroundColor((crop.dim * 255 / 100) << 24);
    }

    @Override protected void onSizeChanged(int x, int y, int oldX, int oldY) {
        super.onSizeChanged(x,y,oldX,oldY);
        transform();
    }

    @Override public void onSurfaceTextureAvailable(SurfaceTexture texture, int width, int height) {
        if (player!=null && keepPlayback && surface==null) {
            try {
                surface=new Surface(texture);
                player.setSurface(surface);
                transform();
                return;
            } catch (RuntimeException error) { release(); }
        }
        release();
        try {
            surface = new Surface(texture);
            MediaPlayer p = player = new MediaPlayer();
            p.setSurface(surface);
            p.setDataSource(file.getAbsolutePath());
            p.setVolume(0f,0f);
            p.setLooping(true);
            p.setOnErrorListener((mp, what, extra) -> { if (mp == player) fail(); return true; });
            p.setOnPreparedListener(mp -> {
                if (mp != player || !isAttachedToWindow()) return;
                try {
                    w = mp.getVideoWidth(); h = mp.getVideoHeight();
                    if (w <= 0 || h <= 0) { fail(); return; }
                    transform();
                    if (keepPlayback && clockStarted>0 && mp.getDuration()>0) {
                        int offset=(int)((android.os.SystemClock.elapsedRealtime()-clockStarted+clockOffset)%mp.getDuration());
                        if(offset>0)mp.seekTo(offset);
                    }
                    if (!powerPaused) mp.start();
                    clockStarted=0;
                    ready = true;
                } catch (RuntimeException bad) { fail(); }
            });
            p.prepareAsync();
        } catch (Exception ex) { fail(); }
    }

    private void fail() {
        release();
        setVisibility(GONE);
        if (error != null) error.run();
    }

    private void release() {
        if (player!=null && ready && keepPlayback) {
            try {
                clockOffset=Math.max(0,player.getCurrentPosition());
                clockStarted=android.os.SystemClock.elapsedRealtime();
            } catch (RuntimeException ignored) { clockStarted=0; }
        }
        ready = false;
        if (player != null) {
            MediaPlayer p = player;
            player = null;
            p.release();
        }
        if (surface != null) {
            surface.release();
            surface = null;
        }
    }

    @Override protected void onDetachedFromWindow() {
        generation++;
        if (powerWatch != null) {
            powerWatch.close();
            powerWatch = null;
        }
        powerPaused = false;
        release();
        if (gif != null) {
            if (gif.getDrawable() instanceof Animatable) ((Animatable)gif.getDrawable()).stop();
            gif.setImageDrawable(null);
        }
        super.onDetachedFromWindow();
    }
    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture texture) {
        if (keepPlayback && isAttachedToWindow() && player!=null && ready) {
            try {
                // Android may discard the window surface while the process remains live.
                player.setSurface(null);
                if (surface!=null) surface.release();
                surface=null;
                return true;
            } catch (RuntimeException ignored) {}
        }
        release();
        return true;
    }
    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture texture, int width, int height) { transform(); }
    @Override public void onSurfaceTextureUpdated(SurfaceTexture texture) {}
}
