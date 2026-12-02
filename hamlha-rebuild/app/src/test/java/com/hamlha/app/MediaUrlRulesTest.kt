package com.hamlha.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaUrlRulesTest {
    @Test
    fun acceptsOnlyHttpAndHttpsLinksWithAHost() {
        assertEquals("https", MediaUrlRules.validateHttpUrl("https://example.com/file.mp4")?.scheme)
        assertEquals("http", MediaUrlRules.validateHttpUrl("http://example.com/file.mp4")?.scheme)
        assertNull(MediaUrlRules.validateHttpUrl("javascript:alert(1)"))
        assertNull(MediaUrlRules.validateHttpUrl("file:///storage/video.mp4"))
        assertNull(MediaUrlRules.validateHttpUrl("https:///missing-host.mp4"))
        assertNull(MediaUrlRules.validateHttpUrl("https://user:pass@example.com/file.mp4"))
    }

    @Test
    fun detectsDirectMediaAndBlocksStreamingManifests() {
        assertEquals("video/mp4", MediaUrlRules.mimeFromExtension("MP4"))
        assertTrue(MediaUrlRules.isAllowedMime("video/mp4", "mp4"))
        assertTrue(MediaUrlRules.isAllowedMime("application/octet-stream", "mp4"))
        assertFalse(MediaUrlRules.isAllowedMime("text/html", "mp4"))
        assertTrue(MediaUrlRules.isBlockedStreamingUrl("https://example.com/live/stream.m3u8"))
        assertTrue(MediaUrlRules.isBlockedStreamingUrl("https://example.com/live/stream.mpd"))
    }

    @Test
    fun detectsExtensionFromContentDispositionFileName() {
        assertEquals("mp4", MediaUrlRules.extensionFromFileName("sample video.mp4"))
        assertEquals("pdf", MediaUrlRules.extensionFromFileName("report.pdf; size=120"))
        assertEquals("", MediaUrlRules.extensionFromFileName("file_without_extension"))
    }

    @Test
    fun rejectsStreamingMimeTypesEvenWhenTheyHaveNoManifestExtension() {
        assertFalse(MediaUrlRules.isAllowedMime("application/vnd.apple.mpegurl", ""))
        assertFalse(MediaUrlRules.isAllowedMime("application/dash+xml", ""))
        assertFalse(MediaUrlRules.isAllowedMime("video/mp2t", ""))
    }

    @Test
    fun sanitizesFileNamesAndAddsAnExtension() {
        assertEquals("video_file.mp4", MediaUrlRules.safeFileName("../video:file.mp4", "mp4"))
        assertTrue(MediaUrlRules.safeFileName(null, "jpg").endsWith(".jpg"))
    }
}
