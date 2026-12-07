package com.wdtt.client

import org.junit.Assert.assertEquals
import org.junit.Test

class ControlApiTest {
    @Test
    fun issuedProfileUsesDedicatedHttpsPortOnTheSameIp() {
        assertEquals("https://138.124.96.127:56443", ControlApi.subscriptionOrigin("138.124.96.127:56000"))
        assertEquals("https://138.124.96.127:56443", ControlApi.subscriptionOrigin("138.124.96.127:56443"))
    }

    @Test
    fun customServersKeepTheirOwnOrigin() {
        assertEquals("https://138.124.96.127:56050", ControlApi.subscriptionOrigin("138.124.96.127:56050"))
        assertEquals("https://example.com:56000", ControlApi.subscriptionOrigin("example.com:56000"))
    }
}
