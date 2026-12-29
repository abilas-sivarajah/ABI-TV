package de.aniworld.tv.data.local

import de.aniworld.tv.platform.SecretCodec
import java.io.File
import java.util.Base64
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

/** Die Kopie der eigenen IPTV-Liste enthält Zugangsdaten und darf nicht lesbar auf dem Gerät liegen. */
class EncryptedTextFileTest {

    private val dir = kotlin.io.path.createTempDirectory("abi-copy").toFile()
    private val file = File(dir, "liste.enc")

    @AfterTest
    fun cleanup() {
        dir.deleteRecursively()
    }

    private val list = "#EXTM3U\n" + (1..20_000).joinToString("\n") { "#EXTINF:-1,Käse TV $it\nhttp://iptv.example/live/benutzer/geheim/$it.ts" }

    @Test
    fun listeKommtUnveraendertZurueckUndIstNichtLesbar() {
        EncryptedTextFile.write(file, TestCodec, list)
        assertEquals(list, EncryptedTextFile.read(file, TestCodec))
        val raw = file.readText(Charsets.ISO_8859_1)
        assertFalse("geheim" in raw || "EXTINF" in raw)

        // Neuer Schlüssel bei jedem Schreiben; die alte Datei wird ersetzt
        EncryptedTextFile.write(file, TestCodec, list)
        assertNotEquals(raw, file.readText(Charsets.ISO_8859_1))
        assertEquals(listOf("liste.enc"), dir.list()?.toList())
    }

    @Test
    fun ohnePassendenSchluesselGibtEsKeinenText() {
        assertNull(EncryptedTextFile.read(file, TestCodec))
        EncryptedTextFile.write(file, TestCodec, list)
        val otherDevice = object : SecretCodec by TestCodec {
            override fun decrypt(stored: String): String? = null
        }
        assertNull(EncryptedTextFile.read(file, otherDevice))
        file.writeText("#EXTM3U\nhttp://klartext.example")
        assertNull(EncryptedTextFile.read(file, TestCodec))
    }

    private object TestCodec : SecretCodec {
        override fun encrypt(plain: String): String = Base64.getEncoder().encodeToString(plain.reversed().toByteArray())
        override fun decrypt(stored: String): String? =
            runCatching { String(Base64.getDecoder().decode(stored)).reversed() }.getOrNull()
    }
}
