package com.israil.hypercast;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.animation.OvershootInterpolator;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** Main Onboarding, Permission Wizard, 6-Digit Pairing Code & Ad Hub Activity. */
public final class MainActivity extends Activity {

    private static final int REQ_MEDIA_PROJECTION = 1001;
    private static final int REQ_OVERLAY = 1002;
    private static final int REQ_POST_NOTIF = 1003;

    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private CyberMotionView motionView;
    private LevelPlayHub levelPlayHub;

    private TextView txtCode;
    private TextView txtStatus;
    private Button btnAccess;
    private Button btnOverlay;
    private Button btnStartCast;
    private Button btnStealth;
    private Button btnRes1080;
    private Button btnRes720;
    private LinearLayout adBannerHost;

    private String selectedRes = "1080p";
    private int selectedFps = 60;

    private final Runnable statusPoller = new Runnable() {
        @Override
        public void run() {
            refreshUiState();
            uiHandler.postDelayed(this, 600L);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        FrameLayout root = new FrameLayout(this);
        motionView = new CyberMotionView(this);
        root.addView(motionView, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);

        ScrollView scroller = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(44, 72, 44, 32);

        TextView header = new TextView(this);
        header.setText("HYPERCAST STUDIO");
        header.setTextSize(24f);
        header.setTypeface(Typeface.DEFAULT_BOLD);
        header.setTextColor(Color.rgb(34, 211, 238));
        header.setGravity(Gravity.CENTER);
        col.addView(header);

        TextView sub = new TextView(this);
        sub.setText("1080p 60FPS WebRTC · Zero-USB Multi-Touch");
        sub.setTextSize(12.5f);
        sub.setTextColor(Color.rgb(148, 163, 184));
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(0, 6, 0, 32);
        col.addView(sub);

        // Big 6-Digit Pairing Code Card with Spring Intro
        LinearLayout codeCard = makeCard(Color.argb(210, 14, 22, 40), Color.rgb(34, 211, 238));
        codeCard.setScaleX(0.86f);
        codeCard.setScaleY(0.86f);
        codeCard.setAlpha(0f);
        codeCard.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(600L)
            .setInterpolator(new OvershootInterpolator(1.2f)).start();

        TextView codeLbl = new TextView(this);
        codeLbl.setText("ENTER THIS CODE ON WEBSITE");
        codeLbl.setTextSize(11f);
        codeLbl.setTypeface(Typeface.DEFAULT_BOLD);
        codeLbl.setTextColor(Color.rgb(148, 163, 184));
        codeLbl.setGravity(Gravity.CENTER);
        codeCard.addView(codeLbl);

        txtCode = new TextView(this);
        txtCode.setText("--- ---");
        txtCode.setTextSize(42f);
        txtCode.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        txtCode.setTextColor(Color.WHITE);
        txtCode.setGravity(Gravity.CENTER);
        txtCode.setPadding(0, 12, 0, 8);
        codeCard.addView(txtCode);

        txtStatus = new TextView(this);
        txtStatus.setText("Allow Permissions Below to Generate Code");
        txtStatus.setTextSize(12.5f);
        txtStatus.setTextColor(Color.rgb(56, 189, 248));
        txtStatus.setGravity(Gravity.CENTER);
        codeCard.addView(txtStatus);
        col.addView(codeCard);

        // Quality Picker Row
        LinearLayout qRow = new LinearLayout(this);
        qRow.setOrientation(LinearLayout.HORIZONTAL);
        qRow.setPadding(0, 22, 0, 12);
        btnRes1080 = makePillBtn("1080p 60FPS", true);
        btnRes720 = makePillBtn("720p 60FPS", false);
        LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        qlp.setMargins(6, 0, 6, 0);
        qRow.addView(btnRes1080, qlp);
        qRow.addView(btnRes720, qlp);
        col.addView(qRow);

        btnRes1080.setOnClickListener(v -> {
            selectedRes = "1080p";
            stylePill(btnRes1080, true);
            stylePill(btnRes720, false);
            pulseAt(v);
        });
        btnRes720.setOnClickListener(v -> {
            selectedRes = "720p";
            stylePill(btnRes1080, false);
            stylePill(btnRes720, true);
            pulseAt(v);
        });

        // Permission Wizard Buttons
        btnAccess = makeActionBtn("1. Enable Multi-Touch Control (Accessibility)", Color.rgb(30, 41, 59));
        btnOverlay = makeActionBtn("2. Allow Stealth Blackout Overlay", Color.rgb(30, 41, 59));
        btnStartCast = makeActionBtn("3. ALLOW STREAM & GENERATE CODE", Color.rgb(6, 182, 212));
        btnStartCast.setTextColor(Color.rgb(4, 16, 26));
        btnStealth = makeActionBtn("Toggle Stealth Black Screen (Save Battery)", Color.rgb(88, 28, 135));

        col.addView(btnAccess, marginParams(10));
        col.addView(btnOverlay, marginParams(10));
        col.addView(btnStartCast, marginParams(16));
        col.addView(btnStealth, marginParams(10));

        btnAccess.setOnClickListener(v -> {
            pulseAt(v);
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            Toast.makeText(this, "Turn ON 'HyperCast Multi-Touch Game Engine'", Toast.LENGTH_LONG).show();
        });

        btnOverlay.setOnClickListener(v -> {
            pulseAt(v);
            if (Build.VERSION.SDK_INT >= 23) {
                startActivityForResult(new Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())), REQ_OVERLAY);
            }
        });

        btnStartCast.setOnClickListener(v -> {
            pulseAt(v);
            if (CastStreamService.isStreaming) {
                Intent st = new Intent(this, CastStreamService.class);
                st.setAction(CastStreamService.ACTION_STOP);
                startService(st);
                return;
            }
            if (Build.VERSION.SDK_INT >= 33) {
                requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, REQ_POST_NOTIF);
            }
            MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
            if (mpm != null) {
                startActivityForResult(mpm.createScreenCaptureIntent(), REQ_MEDIA_PROJECTION);
            }
        });

        btnStealth.setOnClickListener(v -> {
            pulseAt(v);
            if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "First allow Step 2 (Overlay Permission)", Toast.LENGTH_SHORT).show();
                return;
            }
            if (!CastStreamService.isStreaming) {
                Toast.makeText(this, "Start Stream (Step 3) first!", Toast.LENGTH_SHORT).show();
                return;
            }
            Intent si = new Intent(this, CastStreamService.class);
            si.setAction(CastStreamService.ACTION_TOGGLE_STEALTH);
            startService(si);
        });

        scroller.addView(col);
        shell.addView(scroller, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        // Family-safe Unity LevelPlay Banner anchored at bottom
        adBannerHost = new LinearLayout(this);
        adBannerHost.setOrientation(LinearLayout.VERTICAL);
        adBannerHost.setGravity(Gravity.CENTER);
        adBannerHost.setBackgroundColor(Color.rgb(9, 13, 24));
        shell.addView(adBannerHost, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        root.addView(shell, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(root);

        levelPlayHub = new LevelPlayHub(this);
        levelPlayHub.init(adBannerHost);
    }

    private void pulseAt(View v) {
        int[] loc = new int[2];
        v.getLocationOnScreen(loc);
        motionView.spawnBurst(loc[0] + v.getWidth() * 0.5f, loc[1] + v.getHeight() * 0.3f, Color.rgb(34, 211, 238));
        v.animate().scaleX(0.95f).scaleY(0.95f).setDuration(90L)
            .withEndAction(() -> v.animate().scaleX(1f).scaleY(1f).setDuration(120L).start()).start();
    }

    private LinearLayout makeCard(int bg, int stroke) {
        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setPadding(32, 28, 32, 28);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(bg);
        gd.setCornerRadius(34f);
        gd.setStroke(3, stroke);
        ll.setBackground(gd);
        return ll;
    }

    private Button makeActionBtn(String txt, int bg) {
        Button b = new Button(this);
        b.setText(txt);
        b.setTextColor(Color.WHITE);
        b.setTextSize(13.5f);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setAllCaps(false);
        b.setPadding(24, 28, 24, 28);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(bg);
        gd.setCornerRadius(24f);
        b.setBackground(gd);
        return b;
    }

    private Button makePillBtn(String txt, boolean active) {
        Button b = new Button(this);
        b.setText(txt);
        b.setTextSize(12.5f);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setAllCaps(false);
        stylePill(b, active);
        return b;
    }

    private void stylePill(Button b, boolean active) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(active ? Color.argb(60, 34, 211, 238) : Color.rgb(20, 28, 46));
        gd.setCornerRadius(22f);
        gd.setStroke(3, active ? Color.rgb(34, 211, 238) : Color.rgb(51, 65, 85));
        b.setBackground(gd);
        b.setTextColor(active ? Color.rgb(165, 243, 252) : Color.rgb(148, 163, 184));
    }

    private LinearLayout.LayoutParams marginParams(int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, topDp * 2, 0, 4);
        return lp;
    }

    private void refreshUiState() {
        boolean accOk = TouchBridgeService.isServiceConnected();
        boolean ovOk = Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this);

        btnAccess.setText(accOk ? "1. Multi-Touch Control: ACTIVE" : "1. Enable Multi-Touch Control (Accessibility)");
        ((GradientDrawable) btnAccess.getBackground()).setColor(accOk ? Color.rgb(6, 78, 59) : Color.rgb(30, 41, 59));

        btnOverlay.setText(ovOk ? "2. Stealth Blackout Overlay: READY" : "2. Allow Stealth Blackout Overlay");
        ((GradientDrawable) btnOverlay.getBackground()).setColor(ovOk ? Color.rgb(6, 78, 59) : Color.rgb(30, 41, 59));

        motionView.setStreamingActive(CastStreamService.isStreaming);
        if (CastStreamService.isStreaming) {
            String code = CastStreamService.currentPairingCode;
            if (code.length() == 6) {
                txtCode.setText(code.substring(0, 3) + " " + code.substring(3));
            }
            txtStatus.setText(CastStreamService.currentStatusText);
            btnStartCast.setText("STOP STREAMING");
            ((GradientDrawable) btnStartCast.getBackground()).setColor(Color.rgb(225, 29, 72));
            btnStartCast.setTextColor(Color.WHITE);
        } else {
            txtCode.setText("--- ---");
            txtStatus.setText(accOk ? "Tap Step 3 to Generate Code & Stream 1080p60" : "Enable Step 1 (Accessibility) + Step 3 (Stream)");
            btnStartCast.setText("3. ALLOW STREAM & GENERATE CODE");
            ((GradientDrawable) btnStartCast.getBackground()).setColor(Color.rgb(6, 182, 212));
            btnStartCast.setTextColor(Color.rgb(4, 16, 26));
        }
    }

    @Override
    protected void onActivityResult(int reqCode, int resCode, Intent data) {
        super.onActivityResult(reqCode, resCode, data);
        if (reqCode == REQ_MEDIA_PROJECTION && resCode == RESULT_OK && data != null) {
            Intent svc = new Intent(this, CastStreamService.class);
            svc.putExtra(CastStreamService.EXTRA_RESULT_DATA, data);
            svc.putExtra(CastStreamService.EXTRA_RES_MODE, selectedRes);
            svc.putExtra(CastStreamService.EXTRA_FPS, selectedFps);
            if (Build.VERSION.SDK_INT >= 26) {
                try {
                    MainActivity.class.getMethod("startForegroundService", Intent.class).invoke(this, svc);
                } catch (Throwable t) {
                    startService(svc);
                }
            } else {
                startService(svc);
            }
            levelPlayHub.showInterstitialIfReady();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        uiHandler.post(statusPoller);
    }

    @Override
    protected void onPause() {
        uiHandler.removeCallbacks(statusPoller);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (levelPlayHub != null) levelPlayHub.destroy();
        super.onDestroy();
    }
}
