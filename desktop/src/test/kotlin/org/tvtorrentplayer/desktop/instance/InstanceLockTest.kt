package org.tvtorrentplayer.desktop.instance

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

class InstanceLockTest {
    @TempDir
    lateinit var dir: Path

    @Test
    fun aSecondLaunchDoesNotTakeTheLock() {
        val first = InstanceLock(dir.resolve("instance.lock"))
        val second = InstanceLock(dir.resolve("instance.lock"))
        try {
            assertTrue(first.tryAcquire())
            assertFalse(second.tryAcquire())
        } finally {
            first.close()
            second.close()
        }
    }
}
