package com.nuvio.tv.core.tmdb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EpisodeArtFallbacksTest {
    @Test
    fun onlyMissingStillsAndCinemetasLinksMayNeedABackup() {
        assertTrue(EpisodeArtFallbacks.mayNeedBackup(null))
        assertTrue(EpisodeArtFallbacks.mayNeedBackup(" "))
        assertTrue(EpisodeArtFallbacks.mayNeedBackup("https://episodes.metahub.space/tt0321021/2/14/w780.jpg"))
        assertFalse(EpisodeArtFallbacks.mayNeedBackup("https://image.tmdb.org/t/p/original/abc.jpg"))
    }

    @Test
    fun neighbouringEpisodesGetDifferentBackdrops() {
        val art = (1..12).map { "b$it" }
        assertNull(EpisodeArtFallbacks.pickBackdrop(emptyList(), 2, 14))
        assertEquals("only", EpisodeArtFallbacks.pickBackdrop(listOf("only"), 2, 14))
        for (e in 1..23) {
            assertNotEquals(EpisodeArtFallbacks.pickBackdrop(art, 2, e), EpisodeArtFallbacks.pickBackdrop(art, 2, e + 1))
        }
    }
}
