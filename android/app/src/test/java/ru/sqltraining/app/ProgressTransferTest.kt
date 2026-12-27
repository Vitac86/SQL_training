package ru.sqltraining.app

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProgressTransferTest {
    @Test fun onlyKnownProgressIsTransferred() {
        val old = StudyProgress(setOf(1, 2, 404), mapOf(1 to Review(21000, 1)), setOf("0", "1", "23"))
        val current = StudyProgress.decode(old.encode(), setOf(1, 2))
        assertEquals(old.copy(solved = setOf(1, 2), labs = setOf("0", "1")), current)
        assertTrue(runCatching { StudyProgress.decode("{}", emptySet()) }.isFailure)
    }
}
