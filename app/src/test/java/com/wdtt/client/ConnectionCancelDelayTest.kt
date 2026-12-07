package com.wdtt.client

import org.junit.Assert.assertEquals
import org.junit.Test

class ConnectionCancelDelayTest {
    @Test
    fun thresholdIsFiveSecondsFromTheOriginalAttempt() {
        val startedAt = 12_345L

        assertEquals(5_000L, connectionCancelRemainingMs(startedAt, startedAt))
        assertEquals(2_000L, connectionCancelRemainingMs(startedAt, startedAt + 3_000L))
        assertEquals(1L, connectionCancelRemainingMs(startedAt, startedAt + 4_999L))
        assertEquals(0L, connectionCancelRemainingMs(startedAt, startedAt + 5_000L))
        assertEquals(0L, connectionCancelRemainingMs(startedAt, startedAt + 90_000L))
    }

    @Test
    fun aNewAttemptHasItsOwnFullDelay() {
        assertEquals(0L, connectionCancelRemainingMs(3_000L, 10_000L))
        assertEquals(5_000L, connectionCancelRemainingMs(10_000L, 10_000L))
    }
}
