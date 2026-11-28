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

    private final Runnable apply = () -> {
        updatePosted = false;
        arrow.setTranslationX(targetX);
        arrow.setTranslationY(targetY);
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
        int size = Math.round(36 * getResources().getDisplayMetrics().density);
        overlay.addView(arrow, new FrameLayout.LayoutParams(size, size));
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
                    DataInputStream in = new DataInputStream(new BufferedInputStream(client.getInputStream()));
                    while (true) {
                        targetX = in.readInt();
                        targetY = in.readInt();
                        targetVisible = in.readInt() != 0;
                        if (!updatePosted) {
                            updatePosted = true;
                            main.post(apply);
                        }
                    }
                } catch (IOException ignored) {
                    // Client left; wait for the next one.
                }
            }
        } catch (IOException e) {
            stopSelf();
        }
    }

    /** White arrow with a dark outline so it reads on any background. Tip is at the view's top-left. */
    private static final class ArrowView extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        ArrowView(android.content.Context c) {
            super(c);
            fill.setColor(Color.WHITE);
            fill.setShadowLayer(6f, 0f, 2f, 0x80000000);
            stroke.setColor(0xFF0B1020);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeJoin(Paint.Join.ROUND);
            setLayerType(LAYER_TYPE_SOFTWARE, null);
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            float s = w / 24f;
            stroke.setStrokeWidth(1.4f * s);
            path.reset();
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
            canvas.drawPath(path, fill);
            canvas.drawPath(path, stroke);
        }
    }
}
