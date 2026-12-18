package com.nuvio.tv.core.player.thumbnail

/** Fork: names a container the thumbnails cannot read, from the file's first bytes, for the log and the stats screen. */
internal object ThumbContainers {
    private const val TS_SYNC = 0x47.toByte()

    /** "m2ts" for a Blu-ray stream (192-byte packets), "MPEG-TS" for 188-byte ones, else "this container". */
    fun describe(head: ByteArray): String = when {
        syncEvery(head, start = 4, packet = 192) -> "m2ts"
        syncEvery(head, start = 0, packet = 188) -> "MPEG-TS"
        else -> "this container"
    }

    private fun syncEvery(head: ByteArray, start: Int, packet: Int): Boolean {
        var checked = 0
        var at = start
        while (at < head.size && checked < 8) {
            if (head[at] != TS_SYNC) return false
            checked++
            at += packet
        }
        return checked >= 4
    }
}
