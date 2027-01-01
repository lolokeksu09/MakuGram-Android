// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.ventrygram;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Point;
import android.graphics.drawable.Drawable;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Looper;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.widget.FrameLayout;
import androidx.core.util.Consumer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.IMapsProvider;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.WebFile;
import static org.telegram.ventrygram.VentryProjection.*;

/**
 * Interactive single-style preview. Uses the same Telegram WebFile transport as chat locations.
 * Consent lasts for this view only. Nothing here sends a message or requests runtime permissions.
 */
public final class VentryMapProvider implements IMapsProvider {
    @Override public String getMapsAppPackageName() { return ApplicationLoader.applicationContext.getPackageName(); }
    @Override public int getInstallMapsString() { return android.R.string.dialog_alert_title; }
    @Override public void initializeMaps(Context context) {}
    @Override public IMapView onCreateMapView(Context context) { return new MapSession(context); }
    @Override public IMapStyleOptions loadRawResourceStyle(Context c, int resId) { return null; }
    @Override public IMarkerOptions onCreateMarkerOptions() { return new Pin(); }
    @Override public ICircleOptions onCreateCircleOptions() { return new Ring(); }
    @Override public ILatLngBoundsBuilder onCreateLatLngBoundsBuilder() { return new Bounds(); }
    @Override public ICameraUpdate newCameraUpdateLatLng(LatLng p) { return new Move(p, 0, null, 0); }
    @Override public ICameraUpdate newCameraUpdateLatLngZoom(LatLng p, float z) { return new Move(p, zoom(Math.round(z)), null, 0); }
    @Override public ICameraUpdate newCameraUpdateLatLngBounds(ILatLngBounds b, int pad) {
        return new Move(b.getCenter(), 0, (Bounds)b, pad);
    }
    private static final class Move implements ICameraUpdate {
        final LatLng point;
        final int zoom, pad;
        final Bounds bounds;
        Move(LatLng p, int z, Bounds b, int pad) { point = p; zoom = z; bounds = b; this.pad = pad; }
    }

    private static final class Bounds implements ILatLngBoundsBuilder, ILatLngBounds {
        double left, right, top, bottom;
        boolean any;
        public Bounds include(LatLng p) {
            double px = x(p.longitude), py = y(p.latitude);
            if (!any) { left = right = px; top = bottom = py; any = true; }
            else {
                double mid = (left + right) / 2;
                px = mid + delta(px - mid);
                left = Math.min(left, px); right = Math.max(right, px);
                top = Math.min(top, py); bottom = Math.max(bottom, py);
            }
            return this;
        }
        public ILatLngBounds build() { return this; }
        public LatLng getCenter() { return new LatLng(lat((top + bottom) / 2), lon((left + right) / 2)); }
    }

    private static final class Pin implements IMarker, IMarkerOptions {
        MapSession session;
        LatLng pos;
        Bitmap image;
        Drawable drawable;
        Object tag;
        int res;
        float ax = .5f, ay = 1, angle;
        public Object getTag() { return tag; }
        public void setTag(Object value) { tag = value; }
        public LatLng getPosition() { return pos; }
        public void setPosition(LatLng p) { pos = p; redraw(); }
        public void setRotation(float rotation) { angle = rotation; redraw(); }
        public void setIcon(Bitmap b) { image = b; drawable = null; res = 0; redraw(); }
        public void setIcon(int id) { res = id; image = null; drawable = null; redraw(); }
        public void remove() {
            if (session != null) { session.pins.remove(this); redraw(); session = null; }
        }
        private void redraw() { if (session != null) session.view.invalidate(); }
        public Pin position(LatLng p) { pos = p; return this; }
        public Pin icon(Bitmap b) { setIcon(b); return this; }
        public Pin icon(int id) { setIcon(id); return this; }
        public Pin anchor(float x, float y) { ax = x; ay = y; return this; }
        public Pin flat(boolean value) { return this; }
        public Pin title(String title) { return this; }
        public Pin snippet(String snippet) { return this; }
        void draw(Canvas canvas, Point p) {
            canvas.save();
            canvas.translate(p.x, p.y);
            canvas.rotate(angle);
            if (image != null && !image.isRecycled()) {
                canvas.drawBitmap(image, -ax * image.getWidth(), -ay * image.getHeight(), null);
            } else if (res != 0) {
                if (drawable == null) drawable = session.view.getContext().getDrawable(res);
                if (drawable != null) {
                    int w = drawable.getIntrinsicWidth(), h = drawable.getIntrinsicHeight();
                    canvas.translate(-ax * w, -ay * h);
                    drawable.setBounds(0, 0, w, h);
                    drawable.draw(canvas);
                }
            } else session.dot(canvas, 0, 0);
            canvas.restore();
        }
    }

    private static final class Ring implements ICircleOptions, ICircle {
        MapSession session;
        LatLng center;
        double radius;
        int stroke, fill;
        float width = 2;
        public Ring center(LatLng p) { center = p; return this; }
        public Ring radius(double meters) { radius = meters; return this; }
        public Ring strokeColor(int value) { stroke = value; return this; }
        public Ring fillColor(int value) { fill = value; return this; }
        public Ring strokeWidth(int value) { width = value; return this; }
        public Ring strokePattern(List<PatternItem> pattern) { return this; }
        public void setCenter(LatLng p) { center = p; redraw(); }
        public void setRadius(double meters) { radius = meters; redraw(); }
        public double getRadius() { return radius; }
        public void setStrokeColor(int value) { stroke = value; redraw(); }
        public void setFillColor(int value) { fill = value; redraw(); }
        public void remove() {
            if (session != null) { session.rings.remove(this); redraw(); session = null; }
        }
        private void redraw() { if (session != null) session.view.invalidate(); }
    }

    private static final class MapSession implements IMapView, IMap, IProjection, IUISettings, LocationListener {
        final int account = UserConfig.selectedAccount;
        final long owner = Port120.owner(account);
        final ArrayList<Pin> pins = new ArrayList<>();
        final ArrayList<Ring> rings = new ArrayList<>();
        final FrameLayout view;
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final ImageReceiver receiver;
        final float density;
        final LocationManager locations;
        final GestureDetector gestures;
        final ScaleGestureDetector scale;
        final Runnable refresh = this::request;
        final Runnable settle = this::settled;
        void settled() { if (active() && idle != null) idle.run(); }
        ITouchInterceptor dispatch, intercept;
        OnCameraMoveStartedListener start;
        OnMarkerClickListener click;
        Consumer<Location> listener;
        Runnable idle, moving, layout;
        LatLng center = new LatLng(0, 0), gps, fetched;
        int z = 3, oldZoom, width, height, left, top, right, bottom;
        boolean consent, resumed, destroyed, locate, observing, failed;
        final Runnable timeout = this::timedOut;
        void timedOut() { if (!receiver.hasImageLoaded()) { failed = true; view.invalidate(); } }
        android.app.AlertDialog dialog;

        MapSession(Context context) {
            density = context.getResources().getDisplayMetrics().density;
            locations = (LocationManager)context.getSystemService(Context.LOCATION_SERVICE);
            view = new FrameLayout(context) {
                @Override public boolean dispatchTouchEvent(MotionEvent e) {
                    return dispatch == null ? super.dispatchTouchEvent(e) : dispatch.onInterceptTouchEvent(e, super::dispatchTouchEvent);
                }
                @Override public boolean onInterceptTouchEvent(MotionEvent e) {
                    return !consent || intercept == null ? super.onInterceptTouchEvent(e) : intercept.onInterceptTouchEvent(e, super::onInterceptTouchEvent);
                }
                @Override public boolean onTouchEvent(MotionEvent e) { return touch(e); }
                @Override protected void onDraw(Canvas canvas) { drawMap(canvas); }
                @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); attach(); }
                @Override protected void onDetachedFromWindow() { detach(); super.onDetachedFromWindow(); }
                @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
                    super.onLayout(changed,l,t,r,b);
                    if (changed) {
                        if (layout != null) layout.run();
                        schedule();
                    }
                }
            };
            view.setWillNotDraw(false);
            receiver = new ImageReceiver(view);
            receiver.setCurrentAccount(account);
            receiver.setCrossfadeDuration(0);
            view.setContentDescription(Port120.tr("Загрузить карту через Telegram", "Load map via Telegram"));
            view.setOnClickListener(v -> confirm());
            gestures = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
                @Override public boolean onDown(MotionEvent e) { return true; }
                @Override public boolean onSingleTapConfirmed(MotionEvent e) {
                    if (!active()) return false;
                    if (!consent || (failed && !receiver.hasImageLoaded())) return view.performClick();
                    for (int i = pins.size()-1; i >= 0; i--) {
                        Pin pin = pins.get(i);
                        if (pin.pos == null) continue;
                        Point p = toScreenLocation(pin.pos);
                        if (click != null && Math.hypot(p.x-e.getX(), p.y-e.getY()) < 36*density && click.onClick(pin)) return true;
                    }
                    return true;
                }
                @Override public boolean onDoubleTap(MotionEvent e) { if (consent) changeZoom(1); return true; }
                @Override public boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy) {
                    if (!active() || !consent || scale.isInProgress()) return false;
                    if (start != null) start.onCameraMoveStarted(OnCameraMoveStartedListener.REASON_GESTURE);
                    center = new LatLng(lat(y(center.latitude)+dy/pixels()), lon(x(center.longitude)+dx/pixels()));
                    changed(true);
                    return true;
                }
            });
            scale = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                float factor;
                @Override public boolean onScaleBegin(ScaleGestureDetector d) { factor = 1; return consent; }
                @Override public boolean onScale(ScaleGestureDetector d) {
                    factor *= d.getScaleFactor();
                    if (factor > 1.45f || factor < .69f) { changeZoom(factor > 1 ? 1 : -1); factor = 1; }
                    return true;
                }
            });
        }

        boolean active() {
            return !destroyed && resumed && view.isAttachedToWindow() && owner > 0 &&
                    account == UserConfig.selectedAccount && Port120.owner(account) == owner;
        }
        void confirm() {
            if (!active()) return;
            if (consent) { failed = false; fetched = null; schedule(); return; }
            if (dialog != null && dialog.isShowing()) return;
            dialog = new android.app.AlertDialog.Builder(view.getContext())
                .setTitle(Port120.tr("Показать карту?", "Show map?"))
                .setMessage(Port120.tr("Для загрузки карты Telegram получит координаты центра видимой области и масштаб. Разрешение действует до закрытия карты.",
                        "Telegram will receive the center coordinates and zoom to load images until you close this map."))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (d,w) -> {
                    if (active()) { consent = true; view.setContentDescription(Port120.tr("Карта Telegram", "Telegram map")); schedule(); }
                }).show();
        }
        boolean touch(MotionEvent e) {
            if (!active()) return false;
            scale.onTouchEvent(e);
            gestures.onTouchEvent(e);
            if (e.getActionMasked() == MotionEvent.ACTION_UP && consent) {
                view.removeCallbacks(settle);
                view.post(settle);
            }
            return true;
        }
        void changeZoom(int delta) { if (active()) { z = zoom(z+delta); changed(true); } }
        double pixels() { return world(z) * density; }
        int cx() { return (left + view.getWidth() - right) / 2; }
        int cy() { return (top + view.getHeight() - bottom) / 2; }
        public Point toScreenLocation(LatLng p) {
            return new Point(cx() + (int)Math.round(delta(x(p.longitude)-x(center.longitude))*pixels()),
                    cy() + (int)Math.round((y(p.latitude)-y(center.latitude))*pixels()));
        }
        void changed(boolean notify) {
            schedule();
            if (notify && moving != null) moving.run();
            if (idle != null) { view.removeCallbacks(settle); view.postDelayed(settle, 220); }
        }
        void schedule() {
            view.invalidate();
            view.removeCallbacks(refresh);
            if (consent && active()) view.postDelayed(refresh, 260);
        }
        void request() {
            if (!active() || !consent || view.getWidth() <= 0 || view.getHeight() <= 0) return;
            int w = Math.min(640, (int)Math.ceil(view.getWidth()/density));
            int h = Math.min(640, (int)Math.ceil(view.getHeight()/density));
            if (fetched != null && oldZoom == z && width == w && height == h && !failed &&
                    fetched.latitude == center.latitude && fetched.longitude == center.longitude) return;
            width = w; height = h; fetched = center; oldZoom = z; failed = false;
            WebFile tile = WebFile.createWithGeoPoint(center.latitude, center.longitude, 0, w, h, z,
                    Math.min(2, (int)Math.ceil(density)));
            receiver.setImage(ImageLocation.getForWebFile(tile), null, (Drawable)null, null, null, 1);
            view.removeCallbacks(timeout);
            view.postDelayed(timeout, 10000);
            view.invalidate();
        }
        void dot(Canvas canvas, float x, float y) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xffffffff); canvas.drawCircle(x,y,8*density,paint);
            paint.setColor(0xff1962c3); canvas.drawCircle(x,y,6*density,paint);
        }
        void drawMap(Canvas canvas) {
            canvas.drawColor(0xffe6edf2);
            if (!active()) return;
            final boolean ready = fetched != null && z == oldZoom && receiver.hasImageLoaded();
            if (ready) {
                Point origin = toScreenLocation(fetched);
                receiver.setImageCoords(origin.x-width*density/2, origin.y-height*density/2, width*density, height*density);
                receiver.draw(canvas);
            }
            for (Ring ring : rings) {
                if (ring.center == null) continue;
                Point p = toScreenLocation(ring.center);
                float r = (float)(pixels()*ring.radius/(40075016.69*Math.max(.01, Math.cos(Math.toRadians(ring.center.latitude)))));
                paint.setColor(ring.fill); paint.setStyle(Paint.Style.FILL); canvas.drawCircle(p.x,p.y,r,paint);
                paint.setColor(ring.stroke); paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(ring.width); canvas.drawCircle(p.x,p.y,r,paint);
                paint.setStyle(Paint.Style.FILL);
            }
            if (gps != null && locate) { Point p = toScreenLocation(gps); dot(canvas,p.x,p.y); }
            for (Pin pin : pins) if (pin.pos != null) pin.draw(canvas, toScreenLocation(pin.pos));
            if (!ready) {
                float y = cy() + 42*density;
                paint.setColor(0xff15304d); paint.setTextAlign(Paint.Align.CENTER); paint.setTextSize(14*density);
                String label = !consent ? Port120.tr("Нажмите для загрузки карты", "Tap to load map")
                        : failed ? Port120.tr("Карта недоступна · Повторить", "Map unavailable · Retry")
                        : Port120.tr("Загрузка карты…", "Loading map…");
                canvas.drawText(label,cx(),y,paint);
                paint.setTextSize(12*density);
                canvas.drawText(String.format(Locale.US, "%.5f, %.5f", center.latitude,center.longitude),cx(),y+19*density,paint);
            }
        }

        public void moveCamera(ICameraUpdate update) {
            if (destroyed || !(update instanceof Move move) || move.point == null) return;
            if (move.bounds != null) {
                Bounds b = move.bounds;
                int w = Math.max(1,view.getWidth()-left-right-2*move.pad);
                int h = Math.max(1,view.getHeight()-top-bottom-2*move.pad);
                z = 16;
                while (z > 2 && ((b.right-b.left)*pixels() > w || (b.bottom-b.top)*pixels() > h)) z--;
            } else if (move.zoom != 0) z = move.zoom;
            center = move.point;
            changed(true);
        }
        public void animateCamera(ICameraUpdate update) { moveCamera(update); }
        public void animateCamera(ICameraUpdate update, ICancelableCallback cb) { animateCamera(update,0,cb); }
        public void animateCamera(ICameraUpdate update, int ms, ICancelableCallback cb) {
            moveCamera(update);
            if (cb != null) view.post(() -> { if (!destroyed) cb.onFinish(); });
        }
        public float getMaxZoomLevel() { return 19; }
        public float getMinZoomLevel() { return 2; }
        public CameraPosition getCameraPosition() { return new CameraPosition(center, z); }
        public IProjection getProjection() { return this; }
        public void setPadding(int l, int t, int r, int b) {
            left=l; top=t; right=r; bottom=b;
            view.invalidate();
        }
        public IMarker addMarker(IMarkerOptions options) {
            Pin pin = (Pin)options;
            pins.add(pin); pin.session = this; view.invalidate();
            return pin;
        }
        public ICircle addCircle(ICircleOptions options) {
            Ring ring = (Ring)options;
            rings.add(ring); ring.session = this; view.invalidate();
            return ring;
        }
        public void setOnCameraIdleListener(Runnable cb) { idle = cb; }
        public void setOnCameraMoveStartedListener(OnCameraMoveStartedListener cb) { start = cb; }
        public void setOnCameraMoveListener(Runnable cb) { moving = cb; }
        public void setOnMarkerClickListener(OnMarkerClickListener cb) { click = cb; }
        public void setOnMapLoadedCallback(Runnable cb) {
            if (cb != null) view.post(() -> { if (!destroyed) cb.run(); });
        }
        public void setOnLayoutListener(Runnable cb) { layout = cb; }
        public void setOnDispatchTouchEventInterceptor(ITouchInterceptor cb) { dispatch = cb; }
        public void setOnInterceptTouchEventInterceptor(ITouchInterceptor cb) { intercept = cb; }
        public void setMyLocationEnabled(boolean enabled) {
            locate = enabled;
            if (!enabled) { gps = null; stopGps(); view.invalidate(); }
            else startGps();
        }
        public void setOnMyLocationChangeListener(Consumer<Location> cb) { listener = cb; startGps(); }
        private void startGps() {
            if (observing || !locate || locations == null || !active()) return;
            for (String provider : new String[]{LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER}) {
                try {
                    if (locations.isProviderEnabled(provider)) {
                        locations.requestLocationUpdates(provider, 5000L, 10f, this, Looper.getMainLooper());
                        observing = true;
                    }
                } catch (IllegalArgumentException | SecurityException ignored) {
                    // Host handles permission requests. The map also works with a manually selected point.
                }
            }
        }
        private void stopGps() {
            if (observing) {
                try { locations.removeUpdates(this); } catch (SecurityException ignored) {}
                observing = false;
            }
        }
        public void onLocationChanged(Location location) {
            if (!locate || !active()) { stopGps(); return; }
            gps = new LatLng(location.getLatitude(),location.getLongitude());
            if (listener != null) listener.accept(new Location(location));
            view.invalidate();
        }
        public void onProviderDisabled(String provider) {}
        public void onProviderEnabled(String provider) {}
        public void onStatusChanged(String provider,int status,Bundle extras) {}
        public View getView() { return view; }
        public void getMapAsync(Consumer<IMap> cb) {
            view.post(() -> { if (!destroyed) cb.accept(this); });
        }
        private void attach() { receiver.onAttachedToWindow(); startGps(); schedule(); }
        private void detach() { pauseTasks(); receiver.onDetachedFromWindow(); }
        private void pauseTasks() {
            stopGps();
            view.removeCallbacks(refresh); view.removeCallbacks(settle); view.removeCallbacks(timeout);
            receiver.cancelLoadImage(); fetched = null;
        }
        public void onResume() { if (!destroyed) { resumed = true; startGps(); schedule(); } }
        public void onPause() {
            resumed = false;
            if (dialog != null) { dialog.dismiss(); dialog = null; }
            pauseTasks();
        }
        public void onCreate(Bundle saved) {}
        public void onDestroy() {
            destroyed = true; onPause(); consent = false;
            receiver.clearImage();
            for (Pin p : pins) p.session = null;
            for (Ring r : rings) r.session = null;
            pins.clear(); rings.clear();
            layout = idle = moving = null; listener = null; click = null; start = null;
            dispatch = intercept = null;
        }
        public void onLowMemory() { if (!resumed) receiver.clearImage(); }
        // Telegram supplies a single raster style. The native screens own their location controls.
        public void setMapType(int type) {}
        public void setMapStyle(IMapStyleOptions style) {}
        public IUISettings getUiSettings() { return this; }
        public void setMyLocationButtonEnabled(boolean enabled) {}
        public void setZoomControlsEnabled(boolean enabled) {}
        public void setCompassEnabled(boolean enabled) {}
    }
}
