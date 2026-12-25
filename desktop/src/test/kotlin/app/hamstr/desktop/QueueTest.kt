package app.hamstr.desktop

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class QueueTest {
    @Test fun refusedStreamsAreToldFromOtherFailures() {
        // As Cheek and yt-dlp write it.
        assertTrue(Queue.refused("downloading 251: bytes 1048576-1572863: server said 403 Forbidden"))
        assertTrue(Queue.refused("ERROR: unable to download video data: HTTP Error 403: Forbidden"))
        assertFalse(Queue.refused("protocol weird isn't supported yet; download this one with yt-dlp"))
        assertFalse(Queue.refused("bytes 403-410: server said 503 Service Unavailable"))
    }
}
