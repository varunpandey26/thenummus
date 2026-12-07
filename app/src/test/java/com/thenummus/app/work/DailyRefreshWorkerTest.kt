package com.thenummus.app.work

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Duration
import java.time.LocalDateTime

class DailyRefreshWorkerTest {

    @Test
    fun `first run is the next quarter past midnight`() {
        assertEquals(Duration.ofMinutes(14), DailyRefreshWorker.delayUntilNextRun(LocalDateTime.of(2026, 12, 7, 0, 1)))
        assertEquals(Duration.ofHours(24), DailyRefreshWorker.delayUntilNextRun(LocalDateTime.of(2026, 12, 7, 0, 15)))
        assertEquals(Duration.ofHours(9).plusMinutes(15), DailyRefreshWorker.delayUntilNextRun(LocalDateTime.of(2026, 12, 7, 15, 0)))
    }
}
