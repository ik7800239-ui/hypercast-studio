package com.israil.hypercast;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.DisplayMetrics;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import java.lang.reflect.Constructor;
import java.util.HashMap;
import java.util.Map;
import org.json.JSONArray;

/**
 * Zero-USB Simultaneous Multi-Touch Gesture Engine (AccessibilityService).
 * Converts binary-compact WebRTC DataChannel pointer packets into concurrent touches
 * without spawning `adb shell input`, eliminating 30s queue delays.
 */
public final class TouchBridgeService extends AccessibilityService {

    private static volatile TouchBridgeService instance;
    private static Constructor<GestureDescription.StrokeDescription> contStrokeCtor;
    private static boolean ctorChecked = false;

    private final Map<Integer, float[]> activePtrs = new HashMap<>();
    private final Object lock = new Object();
    private HandlerThread workerThread;
    private Handler workerHandler;
    private volatile boolean dispatchScheduled = false;
    private float singleDownX = -1f, singleDownY = -1f;
    private int screenW = 1080, screenH = 2400;

    public static TouchBridgeService getInstance() {
        return instance;
    }

    public static boolean isServiceConnected() {
        return instance != null;
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        refreshMetrics();
        workerThread = new HandlerThread("HyperCastTouchEngine", -8);
        workerThread.start();
        workerHandler = new Handler(workerThread.getLooper());
        initContinueConstructor();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {}

    @Override
    public void onInterrupt() {}

    @Override
    public void onDestroy() {
        instance = null;
        if (workerThread != null) {
            workerThread.quitSafely();
            workerThread = null;
        }
        super.onDestroy();
    }

    private void initContinueConstructor() {
        if (ctorChecked) return;
        ctorChecked = true;
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                contStrokeCtor = GestureDescription.StrokeDescription.class.getConstructor(
                    Path.class, long.class, long.class, boolean.class);
            } catch (Throwable ignored) {}
        }
    }

    public void refreshMetrics() {
        try {
            WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
            if (wm != null) {
                DisplayMetrics dm = new DisplayMetrics();
                wm.getDefaultDisplay().getRealMetrics(dm);
                if (dm.widthPixels > 0 && dm.heightPixels > 0) {
                    screenW = dm.widthPixels;
                    screenH = dm.heightPixels;
                }
            }
        } catch (Throwable ignored) {}
    }

    private float clampX(double nx) {
        return (float) Math.max(2.0, Math.min(screenW - 2.0, nx * screenW));
    }

    private float clampY(double ny) {
        return (float) Math.max(2.0, Math.min(screenH - 2.0, ny * screenH));
    }

    public void handleDirectTouch(int action, double nx, double ny) {
        if (workerHandler == null) return;
        refreshMetrics();
        final float px = clampX(nx);
        final float py = clampY(ny);
        workerHandler.post(() -> {
            try {
                if (action == 0) {
                    singleDownX = px;
                    singleDownY = py;
                    dispatchStroke(px, py, px, py, 24L);
                } else if (action == 2 && singleDownX >= 0f) {
                    float dx = Math.abs(px - singleDownX);
                    float dy = Math.abs(py - singleDownY);
                    if (dx > 8f || dy > 8f) {
                        dispatchStroke(singleDownX, singleDownY, px, py, 32L);
                        singleDownX = px;
                        singleDownY = py;
                    }
                } else if (action == 1) {
                    if (singleDownX >= 0f && (Math.abs(px - singleDownX) > 12f || Math.abs(py - singleDownY) > 12f)) {
                        dispatchStroke(singleDownX, singleDownY, px, py, 32L);
                    }
                    singleDownX = -1f;
                    singleDownY = -1f;
                }
            } catch (Throwable ignored) {}
        });
    }

    public void handleScroll(double nx, double ny, int dy) {
        if (workerHandler == null) return;
        refreshMetrics();
        final float px = clampX(nx);
        final float py = clampY(ny);
        final float endY = Math.max(20f, Math.min(screenH - 20f, py + (dy > 0 ? 280f : -280f)));
        workerHandler.post(() -> dispatchStroke(px, py, px, endY, 140L));
    }

    public void handleMultiPointers(JSONArray ptrsArr) {
        if (workerHandler == null || ptrsArr == null) return;
        refreshMetrics();
        Map<Integer, float[]> incoming = new HashMap<>();
        for (int i = 0; i < ptrsArr.length(); i++) {
            JSONArray item = ptrsArr.optJSONArray(i);
            if (item == null || item.length() < 4) continue;
            int slot = item.optInt(0, 0);
            float px = clampX(item.optDouble(1, 0.5));
            float py = clampY(item.optDouble(2, 0.5));
            if (item.optInt(3, 1) == 1) {
                incoming.put(slot, new float[]{px, py});
            }
        }
        synchronized (lock) {
            // Update active pointer table immediately; coalesce dispatch to 26ms ticks
            Map<Integer, float[]> prevCopy = new HashMap<>(activePtrs);
            activePtrs.clear();
            activePtrs.putAll(incoming);
            if (!dispatchScheduled && !incoming.isEmpty()) {
                dispatchScheduled = true;
                workerHandler.postDelayed(() -> flushMultiTouchFrame(prevCopy), 18L);
            }
        }
    }

    private void flushMultiTouchFrame(Map<Integer, float[]> prevMap) {
        Map<Integer, float[]> snap;
        synchronized (lock) {
            dispatchScheduled = false;
            snap = new HashMap<>(activePtrs);
        }
        if (snap.isEmpty()) return;

        try {
            GestureDescription.Builder gb = new GestureDescription.Builder();
            int count = 0;
            for (Map.Entry<Integer, float[]> e : snap.entrySet()) {
                if (count >= 8) break;
                float[] cur = e.getValue();
                float[] prev = prevMap.get(e.getKey());
                Path p = new Path();
                if (prev != null && (Math.abs(cur[0] - prev[0]) > 2f || Math.abs(cur[1] - prev[1]) > 2f)) {
                    p.moveTo(prev[0], prev[1]);
                    p.lineTo(cur[0], cur[1]);
                } else {
                    p.moveTo(cur[0], cur[1]);
                    p.lineTo(cur[0] + 0.5f, cur[1] + 0.5f);
                }
                GestureDescription.StrokeDescription sd = makeStroke(p, 28L, true);
                gb.addStroke(sd);
                count++;
            }
            if (count > 0) {
                dispatchGesture(gb.build(), null, null);
                // Keep held touches smoothly pulsing while buttons remain pressed
                synchronized (lock) {
                    if (!activePtrs.isEmpty() && !dispatchScheduled) {
                        dispatchScheduled = true;
                        workerHandler.postDelayed(() -> flushMultiTouchFrame(snap), 30L);
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

    private GestureDescription.StrokeDescription makeStroke(Path p, long durationMs, boolean willContinue) {
        if (contStrokeCtor != null) {
            try {
                return contStrokeCtor.newInstance(p, 0L, durationMs, willContinue);
            } catch (Throwable ignored) {}
        }
        return new GestureDescription.StrokeDescription(p, 0L, durationMs);
    }

    private void dispatchStroke(float x1, float y1, float x2, float y2, long durationMs) {
        try {
            Path p = new Path();
            p.moveTo(x1, y1);
            if (Math.abs(x2 - x1) > 1f || Math.abs(y2 - y1) > 1f) {
                p.lineTo(x2, y2);
            }
            GestureDescription.Builder gb = new GestureDescription.Builder();
            gb.addStroke(new GestureDescription.StrokeDescription(p, 0L, Math.max(12L, durationMs)));
            dispatchGesture(gb.build(), null, null);
        } catch (Throwable ignored) {}
    }

    public void performNavAction(String act) {
        if ("back".equals(act)) performGlobalAction(GLOBAL_ACTION_BACK);
        else if ("home".equals(act)) performGlobalAction(GLOBAL_ACTION_HOME);
        else if ("recents".equals(act)) performGlobalAction(GLOBAL_ACTION_RECENTS);
    }
}
