package com.wdtt.client

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ManualCaptchaSessionTest {
    @Test
    fun successCompletesOnceAndCannotBeReplacedByTimeout() = runBlocking {
        val session = ManualCaptchaSession()
        assertEquals(ManualCaptchaStage.WAITING_TO_OPEN, session.state.value.stage)
        assertTrue(session.open())
        assertFalse(session.open())
        val attempt = session.state.value.attempt
        assertTrue(session.pageReady(attempt))
        assertEquals(ManualCaptchaStage.WAITING_FOR_USER, session.state.value.stage)

        session.pageVerified(attempt, "verified")
        session.end(ManualCaptchaEnd.TIMED_OUT)

        assertEquals(ManualCaptchaStage.SUCCEEDED, session.state.value.stage)
        val result = withTimeout(1_000) { session.awaitResult() } as ManualCaptchaResult.Success
        assertEquals("verified", result.token)
    }

    @Test
    fun cancellationDuringLoadIgnoresLaterPageCallbacks() = runBlocking {
        val session = ManualCaptchaSession()
        assertTrue(session.open())
        val attempt = session.state.value.attempt
        session.end(ManualCaptchaEnd.USER_CANCELLED)

        assertFalse(session.pageReady(attempt))
        session.pageVerified(attempt, "late-result")
        assertFalse(session.open())

        assertEquals(ManualCaptchaStage.CANCELLED, session.state.value.stage)
        assertEquals(ManualCaptchaResult.Failure(ManualCaptchaEnd.USER_CANCELLED), session.awaitResult())
    }

    @Test
    fun retryAfterLossOfNetworkRejectsCallbacksFromReplacedView() {
        val session = ManualCaptchaSession()
        assertTrue(session.open())
        val initialAttempt = session.state.value.attempt
        session.pageFailed(initialAttempt, ManualCaptchaLoadError.NETWORK)

        assertFalse(session.pageReady(initialAttempt))
        session.windowRecreated()
        assertTrue(session.open())
        assertEquals(ManualCaptchaStage.LOAD_FAILED, session.state.value.stage)
        assertEquals(ManualCaptchaLoadError.NETWORK, session.state.value.loadError)
        assertTrue(session.retry(initialAttempt))
        assertFalse(session.retry(initialAttempt))
        val retry = session.state.value.attempt
        session.pageVerified(initialAttempt, "late-result")
        session.pageCancelled(initialAttempt)

        assertEquals(ManualCaptchaStage.LOADING, session.state.value.stage)
        assertTrue(session.pageReady(retry))
        assertTrue(session.isPending)
    }

    @Test
    fun activityRecreationKeepsRequestPendingUntilDeadline() = runBlocking {
        val session = ManualCaptchaSession()
        assertTrue(session.open())
        val initialAttempt = session.state.value.attempt
        session.windowRecreated()

        assertEquals(ManualCaptchaStage.WAITING_TO_OPEN, session.state.value.stage)
        assertFalse(session.pageReady(initialAttempt))
        assertTrue(session.open())
        assertTrue(session.state.value.attempt > initialAttempt)
        session.end(ManualCaptchaEnd.TIMED_OUT)

        assertFalse(session.isPending)
        assertEquals(ManualCaptchaStage.TIMED_OUT, session.state.value.stage)
        assertEquals(ManualCaptchaResult.Failure(ManualCaptchaEnd.TIMED_OUT), session.awaitResult())
    }
}
