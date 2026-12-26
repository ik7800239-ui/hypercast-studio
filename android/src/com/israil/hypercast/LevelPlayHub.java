package com.israil.hypercast;

import android.app.Activity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import com.unity3d.mediation.LevelPlay;
import com.unity3d.mediation.LevelPlayAdError;
import com.unity3d.mediation.LevelPlayAdInfo;
import com.unity3d.mediation.LevelPlayConfiguration;
import com.unity3d.mediation.LevelPlayInitError;
import com.unity3d.mediation.LevelPlayInitListener;
import com.unity3d.mediation.LevelPlayInitRequest;
import com.unity3d.mediation.banner.LevelPlayBannerAdView;
import com.unity3d.mediation.banner.LevelPlayBannerAdViewListener;
import com.unity3d.mediation.interstitial.LevelPlayInterstitialAd;
import com.unity3d.mediation.interstitial.LevelPlayInterstitialAdListener;

/** Family-safe Unity LevelPlay Banner + Interstitial manager for HyperCast Studio. */
public final class LevelPlayHub {

    public static final String APP_KEY = "2aaec07b5";
    public static final String AD_UNIT_BANNER = "lbu4wcssnh2xrn27";
    public static final String AD_UNIT_INTERSTITIAL = "xd6xktegcxgbj6dw";

    private final Activity activity;
    private LevelPlayBannerAdView bannerView;
    private LevelPlayInterstitialAd interstitialAd;
    private volatile boolean initialized = false;

    public LevelPlayHub(Activity activity) {
        this.activity = activity;
    }

    public void init(ViewGroup bannerHost) {
        try {
            LevelPlay.setMetaData("is_child_directed", "false");
            LevelPlayInitRequest req = new LevelPlayInitRequest.Builder(APP_KEY).build();
            LevelPlay.init(activity.getApplicationContext(), req, new LevelPlayInitListener() {
                @Override
                public void onInitSuccess(LevelPlayConfiguration cfg) {
                    initialized = true;
                    activity.runOnUiThread(() -> {
                        attachBanner(bannerHost);
                        loadInterstitial();
                    });
                }

                @Override
                public void onInitFailed(LevelPlayInitError err) {}
            });
        } catch (Throwable ignored) {}
    }

    private void attachBanner(ViewGroup host) {
        if (host == null || activity.isFinishing()) return;
        try {
            if (bannerView != null) {
                try { bannerView.destroy(); } catch (Throwable ignored) {}
            }
            bannerView = new LevelPlayBannerAdView(activity, AD_UNIT_BANNER);
            bannerView.setBannerListener(new LevelPlayBannerAdViewListener() {
                @Override public void onAdLoaded(LevelPlayAdInfo i) {}
                @Override public void onAdLoadFailed(LevelPlayAdError e) {}
                @Override public void onAdDisplayed(LevelPlayAdInfo i) {}
                @Override public void onAdDisplayFailed(LevelPlayAdInfo i, LevelPlayAdError e) {}
                @Override public void onAdClicked(LevelPlayAdInfo i) {}
                @Override public void onAdExpanded(LevelPlayAdInfo i) {}
                @Override public void onAdCollapsed(LevelPlayAdInfo i) {}
                @Override public void onAdLeftApplication(LevelPlayAdInfo i) {}
            });
            host.removeAllViews();
            host.addView(bannerView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            bannerView.loadAd();
        } catch (Throwable ignored) {}
    }

    public void loadInterstitial() {
        if (!initialized) return;
        try {
            interstitialAd = new LevelPlayInterstitialAd(AD_UNIT_INTERSTITIAL);
            interstitialAd.setListener(new LevelPlayInterstitialAdListener() {
                @Override public void onAdLoaded(LevelPlayAdInfo i) {}
                @Override public void onAdLoadFailed(LevelPlayAdError e) {}
                @Override public void onAdDisplayed(LevelPlayAdInfo i) {}
                @Override public void onAdDisplayFailed(LevelPlayAdError e, LevelPlayAdInfo i) {}
                @Override public void onAdClicked(LevelPlayAdInfo i) {}
                @Override public void onAdClosed(LevelPlayAdInfo i) { loadInterstitial(); }
                @Override public void onAdInfoChanged(LevelPlayAdInfo i) {}
            });
            interstitialAd.loadAd();
        } catch (Throwable ignored) {}
    }

    public void showInterstitialIfReady() {
        try {
            if (interstitialAd != null && interstitialAd.isAdReady()) {
                interstitialAd.showAd(activity);
            }
        } catch (Throwable ignored) {}
    }

    public void destroy() {
        try {
            if (bannerView != null) bannerView.destroy();
        } catch (Throwable ignored) {}
    }
}
