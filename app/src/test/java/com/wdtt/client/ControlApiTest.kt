package com.wdtt.client

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    @Test
    fun teamsQueueUsesSubscriptionOriginOnlyWhenAdvertisedAndAllowed() {
        val endpoint = "138.124.96.127:56000"
        val enabled = ControlApi.readSubscriptionStatus(endpoint, """{"teams_call_queue":true}""")
        val legacy = ControlApi.readSubscriptionStatus(endpoint, """{"subscription_status":"active"}""")
        val denied = ControlApi.readSubscriptionStatus(
            endpoint,
            """{"teams_call_queue":true,"max_devices":1,"bound_devices":1}""",
        )
        assertEquals("https://138.124.96.127:56443/api/profile/status?action=teams_call_slot", enabled.teamsCallQueueUrl)
        assertNull(legacy.teamsCallQueueUrl)
        assertNull(denied.teamsCallQueueUrl)
        assertEquals("Достигнут лимит устройств (1/1).", denied.error)
    }
}
