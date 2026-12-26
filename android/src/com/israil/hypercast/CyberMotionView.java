package com.israil.hypercast;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/** Fullscreen 60FPS Cyber-Reactor rings, neon grid & touch shockwave particle engine. */
public final class CyberMotionView extends View {

    private static final class Spark {
        float x, y, vx, vy, life, size;
        int color;
    }

    private static final class Ripple {
        float x, y, r, alpha;
        int color;
    }

    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fxPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF arcRect = new RectF();
    private final List<Spark> sparks = new ArrayList<>();
    private final List<Ripple> ripples = new ArrayList<>();
    private final Random rng = new Random();
    private float angle = 0f;
    private volatile boolean streamingActive = false;

    public CyberMotionView(Context ctx) {
        super(ctx);
        gridPaint.setColor(Color.argb(26, 34, 211, 238));
        gridPaint.setStrokeWidth(1.5f);

        ringPaint.setStyle(Paint.Style.STROKE);
        ringPaint.setStrokeCap(Paint.Cap.ROUND);
    }

    public void setStreamingActive(boolean active) {
        this.streamingActive = active;
    }

    public void spawnBurst(float x, float y, int color) {
        Ripple rp = new Ripple();
        rp.x = x;
        rp.y = y;
        rp.r = 8f;
        rp.alpha = 1f;
        rp.color = color;
        ripples.add(rp);

        for (int i = 0; i < 14; i++) {
            double a = (Math.PI * 2.0 * i) / 14.0 + (rng.nextFloat() - 0.5f) * 0.4;
            float spd = 3f + rng.nextFloat() * 6f;
            Spark s = new Spark();
            s.x = x;
            s.y = y;
            s.vx = (float) Math.cos(a) * spd;
            s.vy = (float) Math.sin(a) * spd;
            s.life = 1f;
            s.size = 3f + rng.nextFloat() * 4f;
            s.color = color;
            sparks.add(s);
        }
        postInvalidateOnAnimation();
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
            spawnBurst(ev.getX(), ev.getY(), streamingActive ? Color.rgb(16, 185, 129) : Color.rgb(34, 211, 238));
        }
        return false; // Let clickable controls underneath receive taps cleanly
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        canvas.drawColor(Color.rgb(7, 10, 18));

        // Animated cyber scan-grid
        float step = 72f;
        float offset = (angle * 1.4f) % step;
        for (float y = offset; y < h; y += step) {
            canvas.drawLine(0, y, w, y, gridPaint);
        }
        for (float x = 0; x < w; x += step) {
            canvas.drawLine(x, 0, x, h, gridPaint);
        }

        // Reactor orbital arcs at top-center
        float cx = w * 0.5f;
        float cy = Math.min(h * 0.20f, 220f);
        float baseR = Math.min(w, h) * 0.14f;

        ringPaint.setStrokeWidth(5f);
        ringPaint.setColor(streamingActive ? Color.argb(185, 16, 185, 129) : Color.argb(180, 34, 211, 238));
        arcRect.set(cx - baseR, cy - baseR, cx + baseR, cy + baseR);
        canvas.drawArc(arcRect, angle, 210f, false, ringPaint);

        float r2 = baseR * 0.72f;
        ringPaint.setStrokeWidth(4f);
        ringPaint.setColor(Color.argb(165, 236, 72, 153));
        arcRect.set(cx - r2, cy - r2, cx + r2, cy + r2);
        canvas.drawArc(arcRect, -angle * 1.5f, 175f, false, ringPaint);

        // Shockwaves
        Iterator<Ripple> rIt = ripples.iterator();
        while (rIt.hasNext()) {
            Ripple rp = rIt.next();
            rp.r += 5.5f;
            rp.alpha -= 0.045f;
            if (rp.alpha <= 0f) {
                rIt.remove();
                continue;
            }
            fxPaint.setStyle(Paint.Style.STROKE);
            fxPaint.setStrokeWidth(3.5f);
            fxPaint.setColor(rp.color);
            fxPaint.setAlpha((int) (rp.alpha * 255));
            canvas.drawCircle(rp.x, rp.y, rp.r, fxPaint);
        }

        // Sparks
        Iterator<Spark> sIt = sparks.iterator();
        while (sIt.hasNext()) {
            Spark s = sIt.next();
            s.x += s.vx;
            s.y += s.vy;
            s.vx *= 0.92f;
            s.vy *= 0.92f;
            s.life -= 0.04f;
            if (s.life <= 0f) {
                sIt.remove();
                continue;
            }
            fxPaint.setStyle(Paint.Style.FILL);
            fxPaint.setColor(s.color);
            fxPaint.setAlpha((int) (s.life * 255));
            canvas.drawCircle(s.x, s.y, s.size, fxPaint);
        }

        angle = (angle + (streamingActive ? 3.2f : 1.5f)) % 360f;
        postInvalidateOnAnimation();
    }
}
