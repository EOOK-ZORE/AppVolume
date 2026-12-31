package com.trseimc.appvolume.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BalanceVariantFallbackTest {
    private val fallback = BalanceVariantFallback(preferred = 0, alternate = 1)
    private val attempts = mutableListOf<Int>()
    private val logs = mutableListOf<String>()

    private fun create(available: Int): Int = fallback.create(log = { logs += it }) { variant ->
        attempts += variant
        if (variant != available) throw UnsupportedOperationException("unsupported $variant")
        variant
    }

    @Test
    fun preferredSuccessIsCachedAndLoggedOnce() {
        assertNull(fallback.activeVariant)
        repeat(2) { assertEquals(0, create(0)) }
        assertEquals(0, fallback.activeVariant)
        assertEquals(listOf(0, 0), attempts)
        assertEquals(1, logs.size)
    }

    @Test
    fun alternateSuccessSkipsFailedVariantOnNextSession() {
        assertEquals(1, create(1))
        assertEquals(1, create(1))
        assertEquals(1, fallback.activeVariant)
        assertEquals(listOf(0, 1, 1), attempts)
        assertTrue(logs.single().contains("variant=0"))
        assertTrue(logs.single().contains("variant=1"))
    }

    @Test
    fun staleCacheIsClearedBeforeRetryAndReplacedOnSuccess() {
        create(1)
        attempts.clear()
        fallback.create(log = { logs += it }) { variant ->
            attempts += variant
            if (variant == 1) error("stale")
            assertNull(fallback.activeVariant)
            variant
        }
        assertEquals(0, fallback.activeVariant)
        create(0)
        assertEquals(listOf(1, 0, 0), attempts)
        assertEquals(2, logs.size)
    }

    @Test
    fun bothFailuresReportEachCauseAndResetTheOrder() {
        create(1)
        attempts.clear()
        val error = assertThrows(IllegalStateException::class.java) { create(-1) }
        assertEquals(listOf(1, 0), attempts)
        val message = error.message.orEmpty()
        for (variant in 0..1) {
            assertTrue(message.contains("variant=$variant"))
            assertTrue(message.contains("UnsupportedOperationException: unsupported $variant"))
        }
        assertNull(fallback.activeVariant)
        attempts.clear()
        create(0)
        assertEquals(listOf(0), attempts)
    }

    @Test
    fun enableExceptionReleasesOnlyTheFailedEffectBeforeRetry() {
        val released = mutableListOf<Int>()
        val result = fallback.create(log = { logs += it }) { variant ->
            if (variant == 1) assertEquals(listOf(0), released)
            enableOrRelease(variant, enable = {
                if (it == 0) error("enable failed")
                0
            }, release = { released += it })
        }
        assertEquals(1, result)
        assertEquals(listOf(0), released)
        assertEquals(1, fallback.activeVariant)
        assertTrue(logs.single().contains("enable failed"))
    }

    @Test
    fun nonSuccessStatusIsPreservedEvenWhenReleaseThrows() {
        var releases = 0
        val error = assertThrows(IllegalStateException::class.java) {
            enableOrRelease(Any(), enable = { -7 }, release = {
                releases++
                error("release failed")
            })
        }
        assertEquals(1, releases)
        assertTrue(error.message.orEmpty().contains("-7"))
    }
}
