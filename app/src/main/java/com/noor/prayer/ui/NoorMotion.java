package com.noor.prayer.ui;

import android.annotation.SuppressLint;
import android.app.ActivityManager;
import android.content.Context;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;

/**
 * Material 3 Expressive motion tokens, Android 8+ compatibility,
 * automatic low-end device / battery-saver animation disabling,
 * and GPU-composited micro-interaction helpers.
 */
public final class NoorMotion {

    // M3 Expressive Spring & Easing Tokens
    public static final Interpolator FAST_SPATIAL = new PathInterpolator(0.05f, 0.7f, 0.1f, 1.0f);
    public static final Interpolator EXPRESSIVE_SPRING = new PathInterpolator(0.28f, 1.32f, 0.36f, 1.0f);
    public static final Interpolator STANDARD_EASE = new PathInterpolator(0.2f, 0.0f, 0.0f, 1.0f);
    public static final Interpolator EMPHASIZED_DECEL = new PathInterpolator(0.05f, 0.7f, 0.1f, 1.0f);
    public static final Interpolator EMPHASIZED_ACCEL = new PathInterpolator(0.3f, 0.0f, 0.8f, 0.15f);

    // Duration Tokens (ms)
    public static final long SHORT_PRESS = 130L;
    public static final long SHORT_RELEASE = 220L;
    public static final long MEDIUM_TRANSITION = 280L;
    public static final long SHEET_ENTER = 360L;
    public static final long SHEET_EXIT = 240L;
    public static final long DRAWER_DURATION = 300L;

    // Hardware capability cache (computed once per process)
    private static volatile Boolean cachedLowEndHardware = null;
    private static volatile Boolean cachedHighEndForShaders = null;

    private NoorMotion() {
    }

    /**
     * Returns true for old/weak devices that cannot handle smooth 60fps animations:
     * - Android Go / low-RAM devices
     * - Total RAM < 2.5 GB
     * - Android 8.0 / 8.1 (API 26-27)
     * - Devices with <= 2 CPU cores
     */
    public static boolean isLowEndDevice(Context ctx) {
        Boolean cached = cachedLowEndHardware;
        if (cached != null) return cached;

        boolean lowEnd = false;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            lowEnd = true;
        }
        if (!lowEnd && Runtime.getRuntime().availableProcessors() <= 2) {
            lowEnd = true;
        }
        if (!lowEnd && ctx != null) {
            try {
                ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
                if (am != null) {
                    if (am.isLowRamDevice()) {
                        lowEnd = true;
                    } else {
                        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                        am.getMemoryInfo(mi);
                        long minSmoothRamBytes = 2560L * 1024L * 1024L; // 2.5 GB
                        if (mi.totalMem > 0 && mi.totalMem < minSmoothRamBytes) {
                            lowEnd = true;
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }
        cachedLowEndHardware = lowEnd;
        return lowEnd;
    }

    /**
     * Returns true when animations should be disabled or collapsed to instant transitions:
     * user Reduced Motion setting, low-end hardware (Android 8 / low RAM), or Battery Saver.
     */
    public static boolean isReducedMotion(Context ctx) {
        if (ctx == null) return false;
        if (isLowEndDevice(ctx)) return true;
        try {
            float scale = Settings.Global.getFloat(
                    ctx.getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE,
                    1.0f
            );
            if (scale == 0.0f) return true;
        } catch (Exception ignored) {
        }
        try {
            PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
            if (pm != null && pm.isPowerSaveMode()) return true;
        } catch (Exception ignored) {
        }
        return false;
    }

    /**
     * Only enable heavy AGSL RuntimeShaders on Android 13+ phones with >= 4 GB RAM
     * and normal (non-reduced) motion.
     */
    public static boolean canUseShaders(Context ctx) {
        if (ctx == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false;
        if (isReducedMotion(ctx)) return false;

        Boolean cached = cachedHighEndForShaders;
        if (cached != null) return cached;

        boolean ok = true;
        try {
            ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                long shaderMinRamBytes = 3800L * 1024L * 1024L; // ~3.8 GB (4 GB class devices)
                if (mi.totalMem > 0 && mi.totalMem < shaderMinRamBytes) {
                    ok = false;
                }
            }
        } catch (Exception ignored) {
            ok = false;
        }
        cachedHighEndForShaders = ok;
        return ok;
    }

    public static long duration(Context ctx, long baseMs) {
        return isReducedMotion(ctx) ? 0L : baseMs;
    }

    public static void haptic(View view, String kind) {
        if (view == null) return;
        int code;
        if ("tick".equals(kind)) {
            code = HapticFeedbackConstants.CLOCK_TICK;
        } else if ("confirm".equals(kind)) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                code = HapticFeedbackConstants.CONFIRM;
            } else {
                code = HapticFeedbackConstants.CONTEXT_CLICK;
            }
        } else {
            code = HapticFeedbackConstants.CONTEXT_CLICK;
        }
        view.performHapticFeedback(code);
    }

    /**
     * Attaches interruptible GPU-composited press feedback (scaleX/scaleY only).
     * Automatically skips animation on Android 8 / low-end / reduced-motion devices.
     */
    @SuppressLint("ClickableViewAccessibility")
    public static void attachPressScale(View view, float downScale) {
        view.setOnTouchListener((v, event) -> {
            if (isReducedMotion(v.getContext())) return false;
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    v.animate().cancel();
                    v.animate()
                            .scaleX(downScale)
                            .scaleY(downScale)
                            .setDuration(SHORT_PRESS)
                            .setInterpolator(STANDARD_EASE)
                            .start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.animate().cancel();
                    v.animate()
                            .scaleX(1f)
                            .scaleY(1f)
                            .setDuration(SHORT_RELEASE)
                            .setInterpolator(EXPRESSIVE_SPRING)
                            .start();
                    break;
                default:
                    break;
            }
            return false;
        });
    }

    /**
     * Cancels in-flight animation and performs a crisp fade + gentle vertical entrance.
     * Becomes an instant swap on low-end / Android 8 / reduced-motion devices.
     */
    public static void animatePageEnter(View view) {
        view.animate().cancel();
        if (isReducedMotion(view.getContext())) {
            view.setAlpha(1f);
            view.setTranslationY(0f);
            return;
        }
        view.setAlpha(0f);
        view.setTranslationY(NoorTokens.dpF(view.getContext(), 10f));
        view.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(240L)
                .setInterpolator(EMPHASIZED_DECEL)
                .start();
    }
}
