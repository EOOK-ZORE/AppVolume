package com.trseimc.appvolume.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionScannerTest {
    private val header = "Global session refs:\n  session cnt pid uid name\n"

    @Test
    fun parsesLfTableAndIgnoresSurroundingRowsAndExtraColumns() {
        val text = "90 1 44 10011 before.table\n" + header +
            "  1234   1\t5678  10123  com.example.music  extra\n" +
            "Hardware status:\n91 1 55 10022 after.table\n"
        val sessions = SessionScanner.parse(text) { _, name -> name }
        val expected = AudioSessionInfo(1234, 5678, 10123, "com.example.music", "com.example.music")
        assertEquals(listOf(expected), sessions)
    }

    @Test
    fun handlesShellLineEndingsIncludingHardwareBoundary() {
        val text = header + "10 1 44 10011 com.music\nHardware:\n20 1 55 10022 com.other"
        for (ending in listOf("\r\n", "\r", "\r\r\n")) {
            val sessions = SessionScanner.parse(text.replace("\n", ending)) { _, name -> name }
            assertEquals(listOf(10), sessions.map { it.sessionId })
        }
    }

    @Test
    fun fourColumnRowUsesUidAndPreservesOriginalUser() {
        val sessions = SessionScanner.parse(header + "22 1 66 210123   ") { uid, rawName ->
            assertEquals(210123, uid)
            assertEquals("", rawName)
            "com.example.clone"
        }
        assertEquals(listOf(AudioSessionInfo(22, 66, 210123, "com.example.clone", "")), sessions)
    }

    @Test
    fun skipsNoiseAndKeepsFirstResolvedRowPerSession() {
        val text = header + """
            10 2 33 10111 android.uid.unknown
            Non-table section in the middle
            12 1 22
            14 1 pid uid other
            0 1 11 10022 invalid.id
            10 2 44 10111 com.first
            10 2 55 10111 com.duplicate
            20 1 - 10222 com.second
        """.trimIndent()
        val sessions = SessionScanner.parse(text) { _, name ->
            name.takeUnless { it.startsWith("android.uid.") }
        }
        assertEquals(listOf("com.first", "com.second"), sessions.map { it.packageName })
        assertEquals(listOf(10, 20), sessions.map { it.sessionId })
        assertEquals(listOf(44, 0), sessions.map { it.pid })
    }

    @Test
    fun sharedUidCachesEachRawNameSeparately() {
        val text = header + """
            11 1 31 10111 android.uid.shared
            12 1 32 10111 com.second
            13 1 33 10111 com.second
            14 1 34 10222 com.second
        """.trimIndent()
        val lookups = mutableListOf<Pair<Int, String>>()
        val sessions = SessionScanner.parse(text) { uid, name ->
            lookups += uid to name
            if (name == "android.uid.shared") "com.first" else name
        }
        assertEquals(
            listOf("com.first", "com.second", "com.second", "com.second"),
            sessions.map { it.packageName }
        )
        assertEquals(
            listOf(10111 to "android.uid.shared", 10111 to "com.second", 10222 to "com.second"),
            lookups
        )
    }

    @Test
    fun missingHeaderDoesNotResolveUnrelatedRows() {
        val sessions = SessionScanner.parse("99 1 33 10012 com.other") { _, _ -> error("no table") }
        assertTrue(sessions.isEmpty())
    }

    @Test
    fun fullUidTakesPrecedenceOverAppId() {
        val calls = mutableListOf<Int>()
        val packages = SessionScanner.packagesForUid(210123) { uid ->
            calls += uid
            arrayOf("com.clone")
        }
        assertEquals(listOf(210123), calls)
        assertEquals("com.clone", packages?.single())
    }

    @Test
    fun missingMultiUserPackagesFallBackToAppIdOnlyOnce() {
        for (missing in listOf(null, emptyArray<String>())) {
            val calls = mutableListOf<Int>()
            val packages = SessionScanner.packagesForUid(210123) { uid ->
                calls += uid
                if (uid == 10123) arrayOf("com.owner") else missing
            }
            assertEquals(listOf(210123, 10123), calls)
            assertEquals("com.owner", packages?.single())
        }
        val calls = mutableListOf<Int>()
        assertNull(SessionScanner.packagesForUid(100000) {
            calls += it
            null
        })
        assertEquals(listOf(100000), calls)
    }
}
