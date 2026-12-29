package de.aniworld.pc.platform

import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SingleInstanceTest {

    private val dir: File = createTempDirectory("abi-tv-instance").toFile()
    private val first = SingleInstance(dir)
    private val second = SingleInstance(dir, waitMs = 2_000)

    @AfterTest
    fun cleanUp() {
        first.release()
        second.release()
        dir.deleteRecursively()
    }

    @Test
    fun zweiterStartHoltDasFensterDerLaufendenApp() {
        assertEquals(SingleInstance.Result.ACQUIRED, first.acquire())
        val shown = CountDownLatch(1)
        first.listen { shown.countDown() }

        assertEquals(SingleInstance.Result.SHOWN_IN_RUNNING_APP, second.acquire())
        assertTrue(shown.await(1, TimeUnit.SECONDS))
    }

    /** Nach einem Update startet die neue App, während die alte noch aufräumt. */
    @Test
    fun zweiterStartWartetBisDieErsteAppBeendetIst() {
        assertEquals(SingleInstance.Result.ACQUIRED, first.acquire())
        first.listen { }
        first.stopListening()
        thread {
            Thread.sleep(800)
            first.release()
        }
        assertEquals(SingleInstance.Result.ACQUIRED, second.acquire())
    }

    @Test
    fun haengtDieErsteAppStartetKeineZweite() {
        assertEquals(SingleInstance.Result.ACQUIRED, first.acquire())
        assertEquals(SingleInstance.Result.BLOCKED, second.acquire())
    }
}
