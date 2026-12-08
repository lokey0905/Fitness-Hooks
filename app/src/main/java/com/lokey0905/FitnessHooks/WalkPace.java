package com.lokey0905.FitnessHooks;

import java.util.Locale;

/** Converts walking speed, stride and targets into steps and minutes for the walk page. */
final class WalkPace {
    /** Speed slider range; typed speeds in the advanced mode are not limited to it. */
    static final float MIN_SPEED_KMH = 2f;
    static final float MAX_SPEED_KMH = 8f;
    static final float SPEED_STEP_KMH = 0.5f;
    static final float DEFAULT_SPEED_KMH = 4.5f;
    /** The slider mode always uses this stride; only the advanced mode lets it change. */
    static final double DEFAULT_STRIDE_METERS = 0.70;
    static final String DEFAULT_TARGET_STEPS = "5000";
    static final String DEFAULT_TARGET_KM = "3";

    private WalkPace() {}

    /** Steps per minute, or 0 when either input is missing or not positive. */
    static int stepsPerMinute(double speedKmh, double strideMeters) {
        if (!(speedKmh > 0) || !(strideMeters > 0)) {
            return 0;
        }
        return (int) Math.round(speedKmh * 1000 / 60 / strideMeters);
    }

    /** Steps needed to cover the distance, or 0 when either input is missing or not positive. */
    static long stepsForDistance(double distanceKm, double strideMeters) {
        if (!(distanceKm > 0) || !(strideMeters > 0)) {
            return 0;
        }
        return Math.round(distanceKm * 1000 / strideMeters);
    }

    /** Whole minutes needed to walk the steps, rounded up; 0 when either input is unknown. */
    static long minutesFor(long steps, int stepsPerMinute) {
        if (steps <= 0 || stepsPerMinute <= 0) {
            return 0;
        }
        return (steps + stepsPerMinute - 1) / stepsPerMinute;
    }

    /** The nearest slider position for a typed speed, or the fallback when the speed is unknown. */
    static float sliderSpeed(double speedKmh, float fallback) {
        if (!(speedKmh > 0)) {
            return fallback;
        }
        double clamped = Math.max(MIN_SPEED_KMH, Math.min(MAX_SPEED_KMH, speedKmh));
        return MIN_SPEED_KMH + Math.round((clamped - MIN_SPEED_KMH) / SPEED_STEP_KMH) * SPEED_STEP_KMH;
    }

    /** One decimal, with a dot whatever the locale, so the text can be typed back as is. */
    static String formatSpeed(double speedKmh) {
        return String.format(Locale.ROOT, "%.1f", speedKmh);
    }

    static String formatStride(double strideMeters) {
        return String.format(Locale.ROOT, "%.2f", strideMeters);
    }

    /** Parses a user-typed number; NaN when the text is empty or malformed. */
    static double parse(CharSequence text) {
        if (text == null) {
            return Double.NaN;
        }
        try {
            return Double.parseDouble(text.toString().trim());
        } catch (NumberFormatException invalid) {
            return Double.NaN;
        }
    }
}
