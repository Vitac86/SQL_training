package ru.sqltraining.app

import org.junit.Assert.assertEquals
import org.junit.Test

class MetricScaleTest {
    @Test fun percentagesAlwaysUseTheFullHundredPointRange() {
        val scale = MetricScale.forValues(listOf(47.54, 50.0), percent = true)
        assertEquals(MetricScale(0.0, 100.0), scale)
        assertEquals(0.4754f, scale.fraction(47.54), 0.00001f)
        assertEquals(0.5f, scale.fraction(50.0), 0f)
        assertEquals(0f, scale.fraction(-1.0), 0f)
        assertEquals(1f, scale.fraction(101.0), 0f)
    }

    @Test fun oneSidedValuesKeepZeroAtTheCorrectEdge() {
        val positive = MetricScale.forValues(listOf(20.0, 5.0), percent = false)
        assertEquals(MetricScale(0.0, 20.0), positive)
        assertEquals(0f, positive.fraction(0.0), 0f)
        assertEquals(0.25f, positive.fraction(5.0), 0f)

        val negative = MetricScale.forValues(listOf(-5.0, -20.0), percent = false)
        assertEquals(MetricScale(-20.0, 0.0), negative)
        assertEquals(1f, negative.fraction(0.0), 0f)
        assertEquals(0.75f, negative.fraction(-5.0), 0f)
    }

    @Test fun mixedChangesPositionZeroAccordingToBothExtremes() {
        val scale = MetricScale.forValues(listOf(3.0, -2.0, 6.0), percent = false)
        assertEquals(MetricScale(-2.0, 6.0), scale)
        assertEquals(0f, scale.fraction(-2.0), 0f)
        assertEquals(0.25f, scale.fraction(0.0), 0f)
        assertEquals(1f, scale.fraction(6.0), 0f)
    }

    @Test fun missingOrZeroValuesDoNotDivideByZero() {
        for (values in listOf(emptyList(), listOf(0.0, 0.0))) {
            val scale = MetricScale.forValues(values, percent = false)
            assertEquals(MetricScale(0.0, 0.0), scale)
            assertEquals(0f, scale.fraction(0.0), 0f)
        }
    }
}
