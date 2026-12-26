package com.israil.hypercast;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.media.projection.MediaProjection;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;
import org.webrtc.DataChannel;
import org.webrtc.DefaultVideoDecoderFactory;
import org.webrtc.DefaultVideoEncoderFactory;
import org.webrtc.EglBase;
import org.webrtc.IceCandidate;
import org.webrtc.MediaConstraints;
import org.webrtc.MediaStream;
import org.webrtc.PeerConnection;
import org.webrtc.PeerConnectionFactory;
import org.webrtc.RtpParameters;
import org.webrtc.RtpSender;
import org.webrtc.ScreenCapturerAndroid;
import org.webrtc.SdpObserver;
import org.webrtc.SessionDescription;
import org.webrtc.SurfaceTextureHelper;
import org.webrtc.VideoCapturer;
import org.webrtc.VideoSource;
import org.webrtc.VideoTrack;

/**
 * Foreground MediaProjection + Hardware H.264 1080p60 WebRTC Streaming Service
 * + Firebase Room Signaling + Stealth Black OLED Overlay.
 */
public final class CastStreamService extends Service {

    public static final String EXTRA_RESULT_DATA = "mp_data";
    public static final String EXTRA_RES_MODE = "res_mode";
    public static final String EXTRA_FPS = "fps";
    public static final String ACTION_STOP = "com.israil.hypercast.ACTION_STOP";
    public static final String ACTION_TOGGLE_STEALTH = "com.israil.hypercast.ACTION_STEALTH";

    private static final String FIREBASE_RTDB = "https://jarvis-8381b-default-rtdb.firebaseio.com";
    private static final String CH_ID = "hypercast_stream_ch";

    public static volatile String currentPairingCode = "";
    public static volatile String currentStatusText = "Idle";
    public static volatile boolean isStreaming = false;
    public static volatile boolean isStealthActive = false;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService netExec = Executors.newSingleThreadExecutor();
    private final Set<String> seenWebIce = new HashSet<>();

    private PowerManager.WakeLock wakeLock;
    private EglBase eglBase;
    private PeerConnectionFactory pcFactory;
    private PeerConnection peerConn;
    private VideoCapturer screenCapturer;
    private SurfaceTextureHelper surfaceHelper;
    private VideoSource videoSource;
    private VideoTrack videoTrack;
    private RtpSender videoSender;
    private DataChannel ctrlChannel;

    private volatile boolean pollActive = false;
    private volatile boolean answerApplied = false;
    private volatile int targetBitrate = 10_000_000;
    private volatile int capW = 1080, capH = 2340, capFps = 60;

    private View stealthView;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (intent != null && ACTION_TOGGLE_STEALTH.equals(intent.getAction())) {
            toggleStealthOverlay();
            return START_STICKY;
        }

        Intent mpData = intent != null ? intent.getParcelableExtra(EXTRA_RESULT_DATA) : null;
        if (mpData == null) {
            stopSelf();
            return START_NOT_STICKY;
        }

        String resMode = intent.getStringExtra(EXTRA_RES_MODE);
        int reqFps = intent.getIntExtra(EXTRA_FPS, 60);
        startForegroundSafe();
        acquireWakeLock();
        computeCaptureSize(resMode != null ? resMode : "1080p", reqFps);
        startCastSession(mpData);
        return START_STICKY;
    }

    private void startForegroundSafe() {
        Notification.Builder nb = new Notification.Builder(this)
            .setContentTitle("HyperCast Studio Live (" + currentPairingCode + ")")
            .setContentText("1080p60 WebRTC Stream + Multi-Touch Ready")
            .setSmallIcon(android.R.drawable.presence_video_online)
            .setOngoing(true);

        if (Build.VERSION.SDK_INT >= 26) {
            try {
                NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                Class<?> chCls = Class.forName("android.app.NotificationChannel");
                Object ch = chCls.getConstructor(String.class, CharSequence.class, int.class)
                    .newInstance(CH_ID, "HyperCast Live Stream", 2);
                nm.getClass().getMethod("createNotificationChannel", chCls).invoke(nm, ch);
                nb.getClass().getMethod("setChannelId", String.class).invoke(nb, CH_ID);
            } catch (Throwable ignored) {}
        }
        Notification notif = nb.build();

        if (Build.VERSION.SDK_INT >= 29) {
            try {
                Method m = Service.class.getMethod("startForeground", int.class, Notification.class, int.class);
                m.invoke(this, 7001, notif, 32); // ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                return;
            } catch (Throwable ignored) {}
        }
        startForeground(7001, notif);
    }

    private void acquireWakeLock() {
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "HyperCast:StreamWake");
                wakeLock.acquire(4 * 60 * 60 * 1000L);
            }
        } catch (Throwable ignored) {}
    }

    private void computeCaptureSize(String mode, int fps) {
        DisplayMetrics dm = new DisplayMetrics();
        WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        if (wm != null) wm.getDefaultDisplay().getRealMetrics(dm);
        int rw = Math.max(720, dm.widthPixels);
        int rh = Math.max(1280, dm.heightPixels);

        if ("native".equals(mode)) {
            capW = rw & ~1;
            capH = rh & ~1;
        } else if ("720p".equals(mode)) {
            double scale = 720.0 / Math.min(rw, rh);
            capW = ((int) Math.round(rw * scale)) & ~1;
            capH = ((int) Math.round(rh * scale)) & ~1;
        } else {
            double scale = 1080.0 / Math.min(rw, rh);
            capW = ((int) Math.round(rw * scale)) & ~1;
            capH = ((int) Math.round(rh * scale)) & ~1;
        }
        capFps = Math.max(24, Math.min(60, fps));
    }

    private void startCastSession(Intent mpData) {
        cleanupSession();
        isStreaming = true;
        answerApplied = false;
        seenWebIce.clear();
        currentPairingCode = String.valueOf(100000 + new SecureRandom().nextInt(900000));
        currentStatusText = "Starting 1080p WebRTC...";
        startForegroundSafe();

        PeerConnectionFactory.InitializationOptions initOpts =
            PeerConnectionFactory.InitializationOptions.builder(getApplicationContext())
                .setFieldTrials("WebRTC-H264HighProfile/Enabled/")
                .createInitializationOptions();
        PeerConnectionFactory.initialize(initOpts);

        eglBase = EglBase.create();
        DefaultVideoEncoderFactory encFactory = new DefaultVideoEncoderFactory(eglBase.getEglBaseContext(), true, true);
        DefaultVideoDecoderFactory decFactory = new DefaultVideoDecoderFactory(eglBase.getEglBaseContext());
        pcFactory = PeerConnectionFactory.builder()
            .setVideoEncoderFactory(encFactory)
            .setVideoDecoderFactory(decFactory)
            .createPeerConnectionFactory();

        screenCapturer = new ScreenCapturerAndroid(mpData, new MediaProjection.Callback() {
            @Override
            public void onStop() {
                stopSelf();
            }
        });
        surfaceHelper = SurfaceTextureHelper.create("HyperCastCapture", eglBase.getEglBaseContext());
        videoSource = pcFactory.createVideoSource(true); // isScreencast = true -> sharp text/UI
        screenCapturer.initialize(surfaceHelper, getApplicationContext(), videoSource.getCapturerObserver());
        screenCapturer.startCapture(capW, capH, capFps);

        videoTrack = pcFactory.createVideoTrack("HC_VIDEO", videoSource);
        videoTrack.setEnabled(true);

        List<PeerConnection.IceServer> ice = new ArrayList<>();
        ice.add(PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer());
        ice.add(PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer());

        PeerConnection.RTCConfiguration rtcCfg = new PeerConnection.RTCConfiguration(ice);
        rtcCfg.sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN;

        peerConn = pcFactory.createPeerConnection(rtcCfg, new PeerConnection.Observer() {
            @Override public void onSignalingChange(PeerConnection.SignalingState s) {}
            @Override public void onIceConnectionChange(PeerConnection.IceConnectionState s) {
                currentStatusText = "ICE: " + s.name();
                if (s == PeerConnection.IceConnectionState.CONNECTED) {
                    pollActive = false;
                    currentStatusText = "P2P CONNECTED (" + capW + "x" + capH + " @" + capFps + "FPS)";
                    applyHighBitrate(targetBitrate, capFps);
                }
            }
            @Override public void onIceConnectionReceivingChange(boolean b) {}
            @Override public void onIceGatheringChange(PeerConnection.IceGatheringState s) {}
            @Override public void onIceCandidate(IceCandidate cand) {
                if (cand != null) {
                    netExec.execute(() -> {
                        try {
                            JSONObject j = new JSONObject();
                            j.put("sdpMid", cand.sdpMid);
                            j.put("sdpMLineIndex", cand.sdpMLineIndex);
                            j.put("candidate", cand.sdp);
                            httpReq("POST", FIREBASE_RTDB + "/hypercast_rooms/" + currentPairingCode + "/phone_ice.json", j.toString());
                        } catch (Throwable ignored) {}
                    });
                }
            }
            @Override public void onIceCandidatesRemoved(IceCandidate[] c) {}
            @Override public void onAddStream(MediaStream ms) {}
            @Override public void onRemoveStream(MediaStream ms) {}
            @Override public void onDataChannel(DataChannel dc) {
                attachDataChannel(dc);
            }
            @Override public void onRenegotiationNeeded() {}
        });

        if (peerConn == null) {
            currentStatusText = "WebRTC Init Failed";
            return;
        }
        videoSender = peerConn.addTrack(videoTrack, Collections.singletonList("HC_STREAM"));
        applyHighBitrate(targetBitrate, capFps);

        MediaConstraints sdpCons = new MediaConstraints();
        peerConn.createOffer(new SimpleSdpObserver() {
            @Override
            public void onCreateSuccess(SessionDescription sdp) {
                peerConn.setLocalDescription(new SimpleSdpObserver() {
                    @Override
                    public void onSetSuccess() {
                        netExec.execute(() -> {
                            try {
                                JSONObject room = new JSONObject();
                                JSONObject off = new JSONObject();
                                off.put("type", sdp.type.canonicalForm());
                                off.put("sdp", sdp.description);
                                room.put("offer", off);
                                room.put("created_at", System.currentTimeMillis());
                                httpReq("PUT", FIREBASE_RTDB + "/hypercast_rooms/" + currentPairingCode + ".json", room.toString());
                                currentStatusText = "Code Ready! Waiting for PC Browser...";
                                startSignalingPoll();
                            } catch (Throwable t) {
                                currentStatusText = "Signaling Error: " + t.getMessage();
                            }
                        });
                    }
                }, sdp);
            }
        }, sdpCons);
    }

    private void applyHighBitrate(int bps, int fps) {
        if (videoSender == null) return;
        try {
            RtpParameters params = videoSender.getParameters();
            params.degradationPreference = RtpParameters.DegradationPreference.MAINTAIN_RESOLUTION;
            if (params.encodings != null) {
                for (RtpParameters.Encoding enc : params.encodings) {
                    enc.maxBitrateBps = bps;
                    enc.minBitrateBps = Math.min(bps, 3_500_000);
                    enc.maxFramerate = fps;
                }
            }
            videoSender.setParameters(params);
        } catch (Throwable ignored) {}
    }

    private void attachDataChannel(DataChannel dc) {
        ctrlChannel = dc;
        dc.registerObserver(new DataChannel.Observer() {
            @Override public void onBufferedAmountChange(long prev) {}
            @Override public void onStateChange() {}
            @Override public void onMessage(DataChannel.Buffer buffer) {
                try {
                    ByteBuffer bb = buffer.data;
                    byte[] bytes = new byte[bb.remaining()];
                    bb.get(bytes);
                    String raw = new String(bytes, StandardCharsets.UTF_8);
                    JSONObject obj = new JSONObject(raw);
                    String t = obj.optString("t");
                    TouchBridgeService tb = TouchBridgeService.getInstance();

                    if ("ping".equals(t)) {
                        byte[] pong = "{\"t\":\"pong\"}".getBytes(StandardCharsets.UTF_8);
                        dc.send(new DataChannel.Buffer(ByteBuffer.wrap(pong), false));
                    } else if ("ptrs".equals(t) && tb != null) {
                        tb.handleMultiPointers(obj.optJSONArray("p"));
                    } else if ("touch".equals(t) && tb != null) {
                        tb.handleDirectTouch(obj.optInt("a"), obj.optDouble("x"), obj.optDouble("y"));
                    } else if ("scroll".equals(t) && tb != null) {
                        tb.handleScroll(obj.optDouble("x"), obj.optDouble("y"), obj.optInt("dy"));
                    } else if ("nav".equals(t) && tb != null) {
                        tb.performNavAction(obj.optString("act"));
                    } else if ("stealth".equals(t)) {
                        mainHandler.post(() -> toggleStealthOverlay());
                    } else if ("cfg".equals(t)) {
                        String rm = obj.optString("res", "1080p");
                        int nf = obj.optInt("fps", 60);
                        int nb = obj.optInt("bitrate", 10_000_000);
                        targetBitrate = Math.max(1_500_000, Math.min(16_000_000, nb));
                        computeCaptureSize(rm, nf);
                        if (screenCapturer != null) {
                            screenCapturer.changeCaptureFormat(capW, capH, capFps);
                        }
                        applyHighBitrate(targetBitrate, capFps);
                        currentStatusText = "Live " + capW + "x" + capH + " @" + capFps + "FPS";
                    }
                } catch (Throwable ignored) {}
            }
        });
    }

    private void startSignalingPoll() {
        pollActive = true;
        Runnable tick = new Runnable() {
            @Override
            public void run() {
                if (!pollActive) return;
                netExec.execute(() -> {
                    try {
                        String resp = httpReq("GET", FIREBASE_RTDB + "/hypercast_rooms/" + currentPairingCode + ".json", null);
                        if (resp != null && !resp.equals("null")) {
                            JSONObject room = new JSONObject(resp);
                            if (!answerApplied && room.has("answer") && !room.isNull("answer")) {
                                JSONObject ans = room.getJSONObject("answer");
                                SessionDescription sd = new SessionDescription(
                                    SessionDescription.Type.ANSWER, ans.getString("sdp"));
                                answerApplied = true;
                                peerConn.setRemoteDescription(new SimpleSdpObserver(), sd);
                            }
                            if (answerApplied && room.has("web_ice") && !room.isNull("web_ice")) {
                                JSONObject wIce = room.getJSONObject("web_ice");
                                Iterator<String> keys = wIce.keys();
                                while (keys.hasNext()) {
                                    String k = keys.next();
                                    if (seenWebIce.contains(k)) continue;
                                    seenWebIce.add(k);
                                    JSONObject c = wIce.optJSONObject(k);
                                    if (c != null) {
                                        peerConn.addIceCandidate(new IceCandidate(
                                            c.optString("sdpMid"), c.optInt("sdpMLineIndex"), c.optString("candidate")));
                                    }
                                }
                            }
                        }
                    } catch (Throwable ignored) {}
                });
                if (pollActive) {
                    mainHandler.postDelayed(this, 650L);
                }
            }
        };
        mainHandler.postDelayed(tick, 600L);
    }

    private void toggleStealthOverlay() {
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) return;
        WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        if (wm == null) return;

        if (stealthView != null) {
            try { wm.removeView(stealthView); } catch (Throwable ignored) {}
            stealthView = null;
            isStealthActive = false;
            return;
        }

        LinearLayout blackBox = new LinearLayout(this);
        blackBox.setBackgroundColor(Color.BLACK);
        blackBox.setOrientation(LinearLayout.VERTICAL);
        blackBox.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);

        TextView pill = new TextView(this);
        pill.setText("STEALTH BLACK MODE ACTIVE · TAP HERE TO WAKE PHONE SCREEN");
        pill.setTextColor(Color.argb(120, 34, 211, 238));
        pill.setTextSize(11f);
        pill.setPadding(24, 48, 24, 24);
        pill.setOnClickListener(v -> toggleStealthOverlay());
        blackBox.addView(pill);

        int typeFlag = Build.VERSION.SDK_INT >= 26 ? 2038 : WindowManager.LayoutParams.TYPE_PHONE;
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            typeFlag,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.OPAQUE
        );
        lp.screenBrightness = 0.01f;
        try {
            wm.addView(blackBox, lp);
            stealthView = blackBox;
            isStealthActive = true;
        } catch (Throwable ignored) {}
    }

    private static String httpReq(String method, String urlStr, String body) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setRequestMethod(method);
        conn.setConnectTimeout(7000);
        conn.setReadTimeout(7000);
        if (body != null) {
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json");
            try (OutputStream os = conn.getOutputStream()) {
                os.write(body.getBytes(StandardCharsets.UTF_8));
            }
        }
        try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream()))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            return sb.toString();
        }
    }

    private void cleanupSession() {
        pollActive = false;
        if (ctrlChannel != null) { try { ctrlChannel.close(); } catch (Throwable ignored) {} ctrlChannel = null; }
        if (peerConn != null) { try { peerConn.close(); } catch (Throwable ignored) {} peerConn = null; }
        if (screenCapturer != null) {
            try { screenCapturer.stopCapture(); } catch (Throwable ignored) {}
            try { screenCapturer.dispose(); } catch (Throwable ignored) {}
            screenCapturer = null;
        }
        if (surfaceHelper != null) { try { surfaceHelper.dispose(); } catch (Throwable ignored) {} surfaceHelper = null; }
        if (videoSource != null) { try { videoSource.dispose(); } catch (Throwable ignored) {} videoSource = null; }
        if (eglBase != null) { try { eglBase.release(); } catch (Throwable ignored) {} eglBase = null; }
    }

    @Override
    public void onDestroy() {
        isStreaming = false;
        currentPairingCode = "";
        currentStatusText = "Stopped";
        if (stealthView != null) toggleStealthOverlay();
        cleanupSession();
        if (wakeLock != null && wakeLock.isHeld()) {
            try { wakeLock.release(); } catch (Throwable ignored) {}
        }
        netExec.shutdownNow();
        super.onDestroy();
    }

    private static class SimpleSdpObserver implements SdpObserver {
        @Override public void onCreateSuccess(SessionDescription sd) {}
        @Override public void onSetSuccess() {}
        @Override public void onCreateFailure(String s) {}
        @Override public void onSetFailure(String s) {}
    }
}
