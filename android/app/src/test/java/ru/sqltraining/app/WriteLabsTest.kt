package ru.sqltraining.app

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class WriteLabsTest {
    @Test fun eachReferencePassesOnIsolatedOrders() {
        writeLabs.forEach { assertTrue(it.title, checkLab(it, it.answer).passed) }
    }
    @Test fun validatesSideEffectsAndIntermediateState() {
        assertFalse(checkLab(writeLabs[1], "UPDATE orders SET qty=20 WHERE id=1").passed)
        assertFalse(checkLab(writeLabs[2], "DELETE FROM orders").passed)
        assertFalse(checkLab(writeLabs[3], "BEGIN; UPDATE orders SET qty=1; ROLLBACK;").passed)
        assertTrue(runCatching { checkLab(writeLabs[0], "DROP TABLE orders") }.isFailure)
    }
}
