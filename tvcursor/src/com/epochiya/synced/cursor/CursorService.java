package com.epochiya.synced.cursor;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;

/**
 * Draws the Synced mouse pointer on top of everything. Positions arrive from the Synced input server
 * over loopback TCP (127.0.0.1 only, never the network). The window never takes touches or focus.
 */
public class CursorService extends Service {
    private static final int PORT = 38251;
    private static final long HIDE_AFTER_MS = 4000;

    private final Handler main = new Handler(Looper.getMainLooper());
    private WindowManager windows;
    private FrameLayout overlay;
    private View arrow;
    private ServerSocket server;
    private volatile int targetX, targetY;
    private volatile boolean targetVisible;
    private volatile boolean updatePosted;
    private static volatile boolean linked;
    private int sizePx;
    private boolean centered;

    /** Whether the Synced input server is connected right now. */
    static boolean linked() {
        return linked;
    }

    private final Runnable apply = () -> {
        updatePosted = false;
        arrow.setTranslationX(targetX - (centered ? sizePx / 2f : 0));
        arrow.setTranslationY(targetY - (centered ? sizePx / 2f : 0));
        arrow.setVisibility(targetVisible ? View.VISIBLE : View.GONE);
        main.removeCallbacks(this.hide);
        if (targetVisible) main.postDelayed(this.hide, HIDE_AFTER_MS);
    };

    private final Runnable hide = () -> arrow.setVisibility(View.GONE);

    @Override
    public void onCreate() {
        super.onCreate();
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("cursor", "Pointer", NotificationManager.IMPORTANCE_MIN));
        startForeground(1, new Notification.Builder(this, "cursor")
                .setSmallIcon(R.drawable.ic_cursor)
                .setContentTitle("Synced pointer is ready")
                .build());

        windows = getSystemService(WindowManager.class);
        overlay = new FrameLayout(this);
        arrow = new ArrowView(this);
        sizePx = Math.round(36 * getResources().getDisplayMetrics().density);
        overlay.addView(arrow, new FrameLayout.LayoutParams(sizePx, sizePx));
        arrow.setVisibility(View.GONE);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        windows.addView(overlay, lp);

        Thread t = new Thread(this::serve, "cursor-socket");
        t.setDaemon(true);
        t.start();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        try {
            if (server != null) server.close();
        } catch (IOException ignored) {
        }
        windows.removeView(overlay);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void serve() {
        try {
            server = new ServerSocket(PORT, 1, InetAddress.getLoopbackAddress());
            while (true) {
                try (Socket client = server.accept()) {
                    linked = true;
                    DataInputStream in = new DataInputStream(new BufferedInputStream(client.getInputStream()));
                    while (true) {
                        int x = in.readInt(), y = in.readInt(), z = in.readInt();
                        if (x == STYLE_MARK) {
                            // A style record: y is the size step, z the look.
                            main.post(() -> applyStyle(y, z));
                            continue;
                        }
                        targetX = x;
                        targetY = y;
                        targetVisible = z != 0;
                        if (!updatePosted) {
                            updatePosted = true;
                            main.post(apply);
                        }
                    }
                } catch (IOException ignored) {
                    // Client left (Synced disconnected or was closed): give the TV its own keyboard back.
                } finally {
                    linked = false;
                    QuietKeyboard.release();
                    main.post(hide);
                }
            }
        } catch (IOException e) {
            stopSelf();
        }
    }

    static final int STYLE_MARK = Integer.MIN_VALUE;
    private static final int[] SIZES_DP = {24, 36, 50, 68};
    static final int LIGHT_ARROW = 0, DARK_ARROW = 1, RING = 2, DOT = 3;

    /** Changes the pointer's size (0 small to 3 huge) and look (arrow light or dark, ring, dot). */
    private void applyStyle(int sizeStep, int look) {
        sizePx = Math.round(SIZES_DP[Math.max(0, Math.min(SIZES_DP.length - 1, sizeStep))]
                * getResources().getDisplayMetrics().density);
        centered = look == RING || look == DOT;
        ((ArrowView) arrow).setLook(look);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) arrow.getLayoutParams();
        lp.width = sizePx;
        lp.height = sizePx;
        arrow.setLayoutParams(lp);
        main.post(apply);
    }

    /**
     * The pointer. Arrows (light or dark) point from the view's top-left corner; the ring and the dot are
     * centered on the spot they point at. Every look has a contrasting outline so it reads on any background.
     */
    private static final class ArrowView extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private int look = LIGHT_ARROW;

        ArrowView(android.content.Context c) {
            super(c);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeJoin(Paint.Join.ROUND);
            setLayerType(LAYER_TYPE_SOFTWARE, null);
            setLook(LIGHT_ARROW);
        }

        void setLook(int look) {
            this.look = look;
            boolean dark = look == DARK_ARROW;
            fill.setColor(dark ? 0xFF0B1020 : Color.WHITE);
            fill.setShadowLayer(6f, 0f, 2f, dark ? 0x80FFFFFF : 0x80000000);
            stroke.setColor(dark ? Color.WHITE : 0xFF0B1020);
            rebuild(getWidth());
            invalidate();
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            rebuild(w);
        }

        private void rebuild(int w) {
            float s = w / 24f;
            stroke.setStrokeWidth(1.4f * s);
            path.reset();
            if (look == RING || look == DOT) return;
            path.moveTo(2 * s, 1 * s);
            path.lineTo(18 * s, 11 * s);
            path.lineTo(11 * s, 12.5f * s);
            path.lineTo(15 * s, 20 * s);
            path.lineTo(12 * s, 21.5f * s);
            path.lineTo(8.2f * s, 14 * s);
            path.lineTo(2 * s, 18.5f * s);
            path.close();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), c = w / 2f;
            if (look == RING) {
                Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
                ring.setStyle(Paint.Style.STROKE);
                ring.setStrokeWidth(w * 0.11f);
                ring.setColor(0xFF0B1020);
                canvas.drawCircle(c, c, w * 0.36f, ring);
                ring.setStrokeWidth(w * 0.06f);
                ring.setColor(Color.WHITE);
                canvas.drawCircle(c, c, w * 0.36f, ring);
                canvas.drawCircle(c, c, w * 0.06f, fill);
            } else if (look == DOT) {
                canvas.drawCircle(c, c, w * 0.26f, fill);
                stroke.setStrokeWidth(w * 0.06f);
                canvas.drawCircle(c, c, w * 0.26f, stroke);
            } else {
                canvas.drawPath(path, fill);
                canvas.drawPath(path, stroke);
            }
        }
    }
}
