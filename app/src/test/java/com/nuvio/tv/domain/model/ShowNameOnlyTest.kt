package com.nuvio.tv.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ShowNameOnlyTest {
    @Test
    fun anEpisodeCodeOnTheEndOfAShowNameIsDropped() {
        assertEquals("The Rainmaker", showNameOnly("The Rainmaker S01E10"))
        assertEquals("Show", showNameOnly("Show - S01E03 - Title"))
        assertEquals("The Rainmaker", showNameOnly("The Rainmaker"))
        assertEquals("9-1-1", showNameOnly("9-1-1"))
    }
}
