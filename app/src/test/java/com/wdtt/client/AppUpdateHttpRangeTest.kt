package com.wdtt.client

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppUpdateHttpRangeTest {
    private val etag = "\"apk-v2\""

    @Test
    fun acceptsExactRemainderOfTheSameApk() {
        assertEquals(100L, validatedUpdateRangeTotal("bytes 40-99/100", 40L, 60L, 100L, etag, etag))
        assertEquals(100L, validatedUpdateRangeTotal("bytes 40-99/100", 40L, -1L, 100L, etag, null))
    }

    @Test
    fun rejectsIncorrectOrIncompleteRanges() {
        assertNull(validatedUpdateRangeTotal("bytes 39-99/100", 40L, 61L, 100L, etag, etag))
        assertNull(validatedUpdateRangeTotal("bytes 40-89/100", 40L, 50L, 100L, etag, etag))
        assertNull(validatedUpdateRangeTotal("bytes 40-99/100", 40L, 59L, 100L, etag, etag))
        assertNull(validatedUpdateRangeTotal("bytes 40-99/100", 40L, 60L, 110L, etag, etag))
        assertNull(validatedUpdateRangeTotal("bytes 40-99/*", 40L, 60L, 100L, etag, etag))
    }

    @Test
    fun rejectsWeakAndChangedValidators() {
        assertNull(strongUpdateEtag("W/$etag"))
        assertNull(strongUpdateEtag("unquoted"))
        assertNull(validatedUpdateRangeTotal("bytes 40-99/100", 40L, 60L, 100L, "", null))
        assertNull(validatedUpdateRangeTotal("bytes 40-99/100", 40L, 60L, 100L, etag, "\"apk-v3\""))
    }
}
