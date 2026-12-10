package com.vinesh.healthprism.ui

import com.vinesh.healthprism.domain.model.MetricType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SparklineAxisFormatterTest {

    @Test
    fun formatsStepsAxisLabelsCompactly() {
        val ticks = SparklineAxisFormatter.compute(MetricType.STEPS, listOf(4200.0, 12400.0))
        assertEquals("12.4k", ticks.maxLabel)
        assertEquals("8.3k", ticks.midLabel)
        assertEquals("4.2k", ticks.minLabel)
        assertEquals(4200.0, ticks.minVal, 0.01)
        assertEquals(12400.0, ticks.maxVal, 0.01)
    }

    @Test
    fun formatsSleepAndSkinTempAxisLabelsClearly() {
        val sleepTicks = SparklineAxisFormatter.compute(MetricType.SLEEP, listOf(360.0, 480.0))
        assertEquals("8h 00m", sleepTicks.maxLabel)
        assertEquals("7h 00m", sleepTicks.midLabel)
        assertEquals("6h 00m", sleepTicks.minLabel)

        val tempTicks = SparklineAxisFormatter.compute(MetricType.SKIN_TEMP, listOf(-0.4, 0.6))
        assertEquals("+0.6°", tempTicks.maxLabel)
        assertEquals("+0.1°", tempTicks.midLabel)
        assertEquals("-0.4°", tempTicks.minLabel)
    }

    @Test
    fun flatSeriesExpandsAxisSpanCleanlyWithoutZeroDivision() {
        val flat = SparklineAxisFormatter.compute(MetricType.SPO2, listOf(97.0, 97.0, 97.0))
        assertTrue(flat.maxVal > flat.minVal)
        assertEquals("98%", flat.maxLabel)
        assertEquals("97%", flat.midLabel)
        assertEquals("96%", flat.minLabel)
    }
}
