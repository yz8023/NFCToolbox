package com.zeroui.kit.motion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReboundDampingTest {

    @Test
    fun stockDampingKeepsTheBaseRatio() {
        assertEquals(1f, reboundDampingRatio(1f, 0.5f), 1e-6f)
        assertEquals(0.9f, reboundDampingRatio(0.9f, 0.5f), 1e-6f)
    }

    @Test
    fun knobScalesBetween072And128() {
        assertEquals(0.72f, reboundDampingRatio(1f, 0f), 1e-6f)
        //1.28 *0.9 stays under the1.25 ceiling, so the raw multiplier shows.
        assertEquals(1.152f, reboundDampingRatio(0.9f, 1f), 1e-5f)
        assertEquals(1.0f, reboundDampingRatio(1f, 0.5f), 1e-6f)
        // At base1 the raw1.28 is clamped by the ceiling.
        assertEquals(1.25f, reboundDampingRatio(1f, 1f), 1e-6f)
    }

    @Test
    fun nanFallsBackToStockKnob() {
        assertEquals(reboundDampingRatio(1f, 0.5f), reboundDampingRatio(1f, Float.NaN), 1e-6f)
    }

    @Test
    fun resultIsClampedIntoTheUsableSpringRange() {
        // Huge base must not exceed the1.25 ceiling…
        assertEquals(1.25f, reboundDampingRatio(10f, 1f), 1e-6f)
        // …and a tiny base must not drop below the0.25 floor.
        assertEquals(0.25f, reboundDampingRatio(0.1f, 0f), 1e-6f)
    }

    @Test
    fun outOfRangeKnobsAreCoerced() {
        assertEquals(reboundDampingRatio(1f, 0f), reboundDampingRatio(1f, -3f), 1e-6f)
        assertEquals(reboundDampingRatio(1f, 1f), reboundDampingRatio(1f, 4f), 1e-6f)
    }

    @Test
    fun ratioGrowsMonotonicallyWithDamping() {
        var previous = Float.NEGATIVE_INFINITY
        for (step in 0..20) {
            val ratio = reboundDampingRatio(1f, step / 20f)
            assertTrue("ratio must not shrink ($previous -> $ratio)", ratio >= previous)
            previous = ratio
        }
    }
}
