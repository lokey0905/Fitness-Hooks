package com.lokey0905.FitnessHooks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Locale;

public final class WalkPaceTest {
    @Test
    public void defaultWalkingPaceIsAboutOneHundredSevenStepsPerMinute() {
        assertEquals(107, WalkPace.stepsPerMinute(4.5, 0.7));
        assertEquals(125, WalkPace.stepsPerMinute(6, 0.8));
    }

    @Test
    public void distanceTargetsRoundToTheNearestStep() {
        assertEquals(7143, WalkPace.stepsForDistance(5, 0.7));
        assertEquals(4286, WalkPace.stepsForDistance(3, 0.7));
    }

    @Test
    public void durationRoundsUpToWholeMinutes() {
        assertEquals(67, WalkPace.minutesFor(7143, 107));
        assertEquals(1, WalkPace.minutesFor(1, 107));
        assertEquals(1, WalkPace.minutesFor(107, 107));
    }

    @Test
    public void missingOrNonPositiveInputsGiveZero() {
        assertEquals(0, WalkPace.stepsPerMinute(Double.NaN, 0.7));
        assertEquals(0, WalkPace.stepsPerMinute(4.5, 0));
        assertEquals(0, WalkPace.stepsPerMinute(-1, 0.7));
        assertEquals(0, WalkPace.stepsForDistance(3, Double.NaN));
        assertEquals(0, WalkPace.minutesFor(0, 107));
        assertEquals(0, WalkPace.minutesFor(5000, 0));
    }

    @Test
    public void typedSpeedsSnapToTheNearestSliderPositionWithinItsRange() {
        assertEquals(5f, WalkPace.sliderSpeed(5.2, 4.5f), 0);
        assertEquals(5.5f, WalkPace.sliderSpeed(5.3, 4.5f), 0);
        assertEquals(WalkPace.MIN_SPEED_KMH, WalkPace.sliderSpeed(0.5, 4.5f), 0);
        assertEquals(WalkPace.MAX_SPEED_KMH, WalkPace.sliderSpeed(12, 4.5f), 0);
        assertEquals(6f, WalkPace.sliderSpeed(Double.NaN, 6f), 0);
        assertEquals(6f, WalkPace.sliderSpeed(0, 6f), 0);
        // Every slider position must be a whole number of steps from the start.
        float steps = (WalkPace.DEFAULT_SPEED_KMH - WalkPace.MIN_SPEED_KMH) / WalkPace.SPEED_STEP_KMH;
        assertEquals(Math.round(steps), steps, 0);
    }

    @Test
    public void speedAndStrideTextUsesADotInEveryLocale() {
        Locale previous = Locale.getDefault();
        Locale.setDefault(Locale.GERMANY);
        try {
            assertEquals("4.5", WalkPace.formatSpeed(4.5));
            assertEquals("6.0", WalkPace.formatSpeed(6));
            assertEquals("0.70", WalkPace.formatStride(WalkPace.DEFAULT_STRIDE_METERS));
        } finally {
            Locale.setDefault(previous);
        }
    }

    @Test
    public void parsingAcceptsDecimalsAndRejectsBlankOrMalformedText() {
        assertEquals(0.7, WalkPace.parse(" 0.70 "), 0);
        assertTrue(Double.isNaN(WalkPace.parse("")));
        assertTrue(Double.isNaN(WalkPace.parse(".")));
        assertTrue(Double.isNaN(WalkPace.parse(null)));
    }
}
