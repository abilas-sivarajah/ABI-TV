package de.aniworld.pc.platform

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException

/**
 * Sorgt dafür, dass ABI TV nur einmal läuft: Jede App hält Merkliste und Verlauf im Speicher und schreibt sie als
 * Ganzes auf die Platte – zwei gleichzeitig überschrieben sich gegenseitig die Daten.
 *
 * Die laufende App hält eine Dateisperre, die Windows auch nach einem Absturz selbst wieder löst. Ein zweiter Start
 * legt eine Anfrage daneben; die laufende App löscht sie und holt ihr Fenster nach vorn.
 */
class SingleInstance(
    dir: File,
    /** Beim Beenden kann die App noch ein paar Sekunden aufräumen, so lange auf die Sperre warten. */
    private val waitMs: Long = 8_000
) {
    enum class Result { ACQUIRED, SHOWN_IN_RUNNING_APP, BLOCKED }

    private val lockFile = File(dir, "abi-tv.lock")
    private val showRequest = File(dir, "abi-tv.show")

    // Die Sperre gilt, solange die Datei offen ist: bis zum Prozessende festhalten
    private var file: RandomAccessFile? = null
    private var lock: FileLock? = null

    @Volatile
    private var listener: Thread? = null

    fun acquire(): Result {
        if (tryLock()) return Result.ACQUIRED
        // Ohne Anfrage (Ordner nicht beschreibbar) bleibt nur das Warten auf die Sperre
        val asked = runCatching { showRequest.writeText("") }.isSuccess
        val deadline = System.currentTimeMillis() + waitMs
        while (System.currentTimeMillis() < deadline) {
            Thread.sleep(POLL_MS)
            if (asked && !showRequest.exists()) return Result.SHOWN_IN_RUNNING_APP
            if (tryLock()) return Result.ACQUIRED
        }
        showRequest.delete()
        return Result.BLOCKED
    }

    /** Ruft [onShow] auf, wenn die App ein zweites Mal gestartet wird. Läuft bis [stopListening]. */
    fun listen(onShow: () -> Unit) {
        showRequest.delete()
        listener = Thread({
            while (listener === Thread.currentThread()) {
                if (showRequest.exists() && showRequest.delete()) onShow()
                Thread.sleep(POLL_MS)
            }
        }, "single-instance").apply {
            isDaemon = true
            start()
        }
    }

    /** Ab jetzt wartet ein zweiter Start auf das Ende dieser App, statt ein Fenster zu holen, das gerade zugeht. */
    fun stopListening() {
        listener = null
    }

    /** Nur für Tests: In der App löst das Prozessende die Sperre. */
    fun release() {
        stopListening()
        runCatching { lock?.release() }
        runCatching { file?.close() }
        lock = null
        file = null
    }

    private fun tryLock(): Boolean {
        val opened = try {
            RandomAccessFile(lockFile, "rw")
        } catch (e: IOException) {
            // Lässt sich die Sperre gar nicht anlegen, lieber ohne sie starten als überhaupt nicht
            return true
        }
        val acquired = try {
            opened.channel.tryLock()
        } catch (e: OverlappingFileLockException) {
            null
        } catch (e: IOException) {
            opened.close()
            return true
        }
        if (acquired == null) {
            opened.close()
            return false
        }
        file = opened
        lock = acquired
        return true
    }

    private companion object {
        const val POLL_MS = 300L
    }
}
