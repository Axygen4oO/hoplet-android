package com.wdtt.client

internal const val CONNECTION_CANCEL_DELAY_MS = 5_000L

internal fun connectionCancelRemainingMs(startedAtMs: Long, nowMs: Long): Long =
    (CONNECTION_CANCEL_DELAY_MS - (nowMs - startedAtMs).coerceAtLeast(0L)).coerceAtLeast(0L)
