package com.wdtt.client

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateRuntimeTest {
    @Test
    fun encodesAndDecodesSnapshotWithoutLosingFields() {
        val snapshot = AppUpdateDownloadSnapshot(
            phase = AppUpdatePhase.WAITING_FOR_NETWORK,
            versionTag = "1.4.4",
            source = RemoteVersionSource.Release,
            releaseUrl = "https://example.test/releases/v1.4.4",
            downloadUrl = "https://example.test/hoplet.apk",
            releaseNotes = "Important fixes",
            isPrerelease = true,
            downloadFileName = "hoplet.apk",
            downloadSizeBytes = 42_000_000L,
            expectedSha256 = "abc",
            sha256AssetUrl = "https://example.test/hoplet.apk.sha256",
            filePath = "C:/updates/hoplet.apk",
            tempFilePath = "C:/updates/hoplet.part",
            downloadedBytes = 12_345L,
            totalBytes = 67_890L,
            speedBytesPerSecond = 456L,
            estimatedRemainingMs = 789L,
            startedAt = 111L,
            updatedAt = 222L,
            lastError = "network lost",
            lastVerifiedSha256 = "def",
            statusMessage = "Waiting for network",
            rangeSupported = true,
            partialEtag = "\"part-v1\"",
            autoResumeOnNetwork = true,
        )

        val decoded = decodeAppUpdateSnapshot(encodeAppUpdateSnapshot(snapshot))

        assertEquals(snapshot, decoded)
        assertTrue(decoded.matchesVersion("v1.4.4"))
    }

    @Test
    fun fallsBackToIdleSnapshotWhenStoredStateIsInvalid() {
        val decoded = decodeAppUpdateSnapshot("{not-json")

        assertEquals(AppUpdatePhase.IDLE, decoded.phase)
        assertTrue(decoded.versionTag.isBlank())
        assertFalse(decoded.autoResumeOnNetwork)
        assertTrue(decoded.partialEtag.isBlank())
    }

    @Test
    fun tagOnlySnapshotCannotOverwriteInstallableReleaseForSameVersion() {
        val release = AppUpdateDownloadSnapshot(
            phase = AppUpdatePhase.READY_TO_INSTALL,
            versionTag = "v1.5.0",
            source = RemoteVersionSource.Release,
            releaseUrl = "https://github.com/example/app/releases/tag/v1.5.0",
            downloadUrl = "https://github.com/example/app/releases/download/v1.5.0/app-release.apk",
            downloadFileName = "app-release.apk",
            releaseNotes = "Release notes",
        )
        val tag = release.copy(
            phase = AppUpdatePhase.IDLE,
            source = RemoteVersionSource.Tag,
            downloadUrl = "",
            downloadFileName = "",
            releaseNotes = "",
        )

        assertEquals(release, mergeUpdateDownloadSnapshot(release, tag))
    }
}
