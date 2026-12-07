package com.wdtt.client

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HashCheckHelperTest {
    @Test
    fun nativeAuthErrorBecomesAnActionableStatus() {
        val result = HashCheckHelper.anonymousResult(
            hash = "example-join-hash",
            status = "error",
            message = "VK returns error: Call requires auth:",
        )

        assertEquals("example-join-hash", result.hash)
        assertEquals("auth_required", result.status)
        assertTrue(result.message.contains("без аккаунта VK"))
    }

    @Test
    fun closedCallKeepsItsStatusAndMessage() {
        val message = "Звонок не найден или закрыт"
        val result = HashCheckHelper.anonymousResult("example-join-hash", "dead", message)

        assertEquals(HashCheckResult("example-join-hash", "dead", message), result)
    }
}
