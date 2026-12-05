package com.ocean244.filerevpulse.cloud

import com.ocean244.filerevpulse.data.ScanSource
import com.ocean244.filerevpulse.data.ScannedEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudScannerTest {
    @Test fun pkceChallengeMatchesRfc7636Example() {
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", CloudScanner.pkceChallenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))
    }
    @Test fun summaryKeepsDuplicateAndOldCategoriesDisjoint() {
        val old = System.currentTimeMillis() - 400L * 24 * 60 * 60 * 1000
        val now = System.currentTimeMillis()
        val entries = listOf(
            ScannedEntry("1", "copy.txt", "/a", 100, old, old, contentHash = "sha256:same"),
            ScannedEntry("2", "renamed.txt", "/b", 100, old, old, contentHash = "sha256:same"),
            ScannedEntry("3", "other.txt", "/", 50, now, now)
        )
        val summary = CloudScanner.buildSummary(ScanSource.LOCAL_STORAGE, 3, 0, 250, 1000, entries)
        assertEquals(2, summary.duplicatesCount)
        assertEquals(2, summary.olderThanOneYearCount)
        assertEquals(250L, summary.breakdowns.sumOf { it.sizeBytes })
        assertTrue(summary.entries.take(2).all { it.isDuplicate })
    }
    @Test fun namesAndSizesAloneDoNotMakeDuplicates() {
        val entries = listOf(ScannedEntry("1", "file", "/a", 10, 0, 0, contentHash = "sha256:first"), ScannedEntry("2", "file", "/b", 10, 0, 0, contentHash = "sha256:second"), ScannedEntry("3", "file", "/c", 10, 0, 0))
        assertEquals(0, CloudScanner.buildSummary(ScanSource.LOCAL_STORAGE, 3, 0, 30, 1000, entries).duplicatesCount)
    }
    @Test fun zeroByteFilesAreEmptyRatherThanDuplicateMatches() {
        val entries = listOf(ScannedEntry("1", "empty", "/a", 0, 0, 0), ScannedEntry("2", "empty", "/b", 0, 0, 0))
        val summary = CloudScanner.buildSummary(ScanSource.LOCAL_STORAGE, 2, 0, 0, 1000, entries)
        assertEquals(2, summary.emptyFilesCount)
        assertEquals(0, summary.duplicatesCount)
    }
}
