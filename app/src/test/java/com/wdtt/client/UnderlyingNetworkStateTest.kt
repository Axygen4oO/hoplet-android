package com.wdtt.client

import com.wdtt.client.UnderlyingNetworkState.Action
import com.wdtt.client.UnderlyingTransport.CELLULAR
import com.wdtt.client.UnderlyingTransport.ETHERNET
import com.wdtt.client.UnderlyingTransport.WIFI
import org.junit.Assert.assertEquals
import org.junit.Test

class UnderlyingNetworkStateTest {
    private val wifi = UnderlyingPath(1, WIFI, listOf("wlan0", "192.168.1.10/24"))
    private val cell = UnderlyingPath(2, CELLULAR, listOf("rmnet0", "10.0.0.2/24"))
    private val ethernet = UnderlyingPath(3, ETHERNET, listOf("eth0", "192.168.2.10/24"))

    @Test
    fun backgroundNetworkEventsDoNotRestartTheCurrentPath() {
        val state = UnderlyingNetworkState()
        val paths = listOf(UnderlyingCandidate(wifi, true), UnderlyingCandidate(cell, true))
        assertEquals(Action.NONE, state.apply(wifi, enabled = true, stopOnWifi = false))
        val selected = selectUnderlyingPath(paths, wifi.networkId, state.current)
        assertEquals(wifi, selected)
        assertEquals(Action.NONE, state.apply(selected, enabled = true, stopOnWifi = false))
        assertEquals(Action.NONE, state.apply(wifi, enabled = true, stopOnWifi = false))
    }

    @Test
    fun handlesBothHandoffDirectionsAndAnImmediateSecondSwitch() {
        val state = UnderlyingNetworkState()
        state.apply(wifi, enabled = true, stopOnWifi = false)
        assertEquals(Action.RESTART, state.apply(cell, enabled = true, stopOnWifi = false))
        assertEquals(Action.RESTART, state.apply(wifi, enabled = true, stopOnWifi = false))
        assertEquals(Action.RESTART, state.apply(ethernet, enabled = true, stopOnWifi = false))
        assertEquals(Action.NONE, state.apply(ethernet, enabled = true, stopOnWifi = false))
    }

    @Test
    fun lossWaitsOnceAndReturningNetworkResumesEvenWithTheSameHandle() {
        val state = UnderlyingNetworkState()
        state.apply(wifi, enabled = true, stopOnWifi = false)
        assertEquals(Action.PAUSE, state.apply(null, enabled = true, stopOnWifi = false))
        assertEquals(Action.NONE, state.apply(null, enabled = true, stopOnWifi = false))
        assertEquals(Action.RESUME, state.apply(wifi, enabled = true, stopOnWifi = false))
        assertEquals(Action.NONE, state.apply(wifi, enabled = true, stopOnWifi = false))
    }

    @Test
    fun startupWithoutNetworkWaitsAndManualStopPreventsResume() {
        val state = UnderlyingNetworkState()
        assertEquals(Action.PAUSE, state.apply(null, enabled = true, stopOnWifi = false))
        assertEquals(Action.NONE, state.apply(null, enabled = false, stopOnWifi = false))
        assertEquals(Action.NONE, state.apply(cell, enabled = false, stopOnWifi = false))
        assertEquals(Action.NONE, state.apply(cell, enabled = true, stopOnWifi = false))
    }

    @Test
    fun wifiPolicyAppliesOnHandoffAndOnReturnFromOffline() {
        val state = UnderlyingNetworkState()
        assertEquals(Action.NONE, state.apply(wifi, enabled = true, stopOnWifi = true))
        assertEquals(Action.RESTART, state.apply(cell, enabled = true, stopOnWifi = true))
        assertEquals(Action.STOP_ON_WIFI, state.apply(wifi, enabled = true, stopOnWifi = true))
        assertEquals(Action.PAUSE, state.apply(null, enabled = true, stopOnWifi = true))
        assertEquals(Action.STOP_ON_WIFI, state.apply(wifi, enabled = true, stopOnWifi = true))
    }

    @Test
    fun wifiRoamingAndReaddressingAreTransportChanges() {
        val state = UnderlyingNetworkState()
        state.apply(wifi, enabled = true, stopOnWifi = true)
        val otherAccessPoint = wifi.copy(networkId = 4)
        assertEquals(Action.RESTART, state.apply(otherAccessPoint, enabled = true, stopOnWifi = true))
        val readdressed = otherAccessPoint.copy(link = listOf("wlan0", "192.168.55.6/24"))
        assertEquals(Action.RESTART, state.apply(readdressed, enabled = true, stopOnWifi = true))
    }

    @Test
    fun prefersPhysicalDefaultAndFallsBackToValidatedPathsBehindVpn() {
        val paths = listOf(
            UnderlyingCandidate(wifi, false),
            UnderlyingCandidate(cell, true),
        )
        assertEquals(cell, selectUnderlyingPath(paths, defaultNetworkId = 99L, previous = wifi))
        assertEquals(wifi, selectUnderlyingPath(paths, defaultNetworkId = wifi.networkId, previous = cell))
        assertEquals(wifi, selectUnderlyingPath(paths.take(1), defaultNetworkId = null, previous = cell))
        assertEquals(ethernet, selectUnderlyingPath(
            paths + UnderlyingCandidate(ethernet, true), defaultNetworkId = 99L, previous = cell,
        ))
    }
}
