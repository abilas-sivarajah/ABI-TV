package de.aniworld.tv.data.local

import de.aniworld.tv.platform.SecretCodec
import java.io.File
import java.io.IOException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.CipherOutputStream
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Legt lange Texte verschlüsselt ab (die Kopie der eigenen IPTV-Liste enthält in jeder Senderadresse Benutzername
 * und Passwort). [SecretCodec] ist nur für kurze Geheimnisse gedacht – der Android-Keystore bräuchte für viele
 * Megabyte zu lange. Er schützt hier deshalb nur den Schlüssel, der für jede Datei neu gewürfelt wird und in der
 * ersten Zeile steht. Gelesen und geschrieben wird als Strom, damit große Listen nicht mehrfach im Speicher liegen.
 */
internal object EncryptedTextFile {

    private const val TRANSFORMATION = "AES/CTR/NoPadding"
    private const val KEY_BYTES = 16
    private const val IV_BYTES = 16
    private const val MAX_HEADER_BYTES = 4096

    fun write(file: File, codec: SecretCodec, text: String) {
        val secret = ByteArray(KEY_BYTES + IV_BYTES).also { SecureRandom().nextBytes(it) }
        file.parentFile?.mkdirs()
        // Erst vollständig schreiben, dann ersetzen: Bricht das Schreiben ab, bleibt die alte Datei
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.outputStream().buffered().use { out ->
            out.write(codec.encrypt(secret.toHex()).toByteArray(Charsets.US_ASCII))
            out.write('\n'.code)
            CipherOutputStream(out, cipher(Cipher.ENCRYPT_MODE, secret)).bufferedWriter(Charsets.UTF_8).use { it.write(text) }
        }
        if (!tmp.renameTo(file)) {
            file.delete()
            if (!tmp.renameTo(file)) throw IOException("${file.name} konnte nicht ersetzt werden")
        }
    }

    /** Null, wenn die Datei fehlt oder der Schlüssel nicht (mehr) lesbar ist. */
    fun read(file: File, codec: SecretCodec): String? {
        if (!file.isFile) return null
        file.inputStream().buffered().use { input ->
            val header = StringBuilder()
            while (true) {
                val byte = input.read()
                if (byte == '\n'.code) break
                if (byte < 0 || header.length >= MAX_HEADER_BYTES) return null
                header.append(byte.toChar())
            }
            val secret = codec.decrypt(header.toString())?.hexToBytes()?.takeIf { it.size == KEY_BYTES + IV_BYTES } ?: return null
            return CipherInputStream(input, cipher(Cipher.DECRYPT_MODE, secret)).reader(Charsets.UTF_8).readText()
        }
    }

    private fun cipher(mode: Int, secret: ByteArray): Cipher = Cipher.getInstance(TRANSFORMATION).apply {
        init(mode, SecretKeySpec(secret, 0, KEY_BYTES, "AES"), IvParameterSpec(secret, KEY_BYTES, IV_BYTES))
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private fun String.hexToBytes(): ByteArray? =
        if (length % 2 != 0) null else runCatching { ByteArray(length / 2) { substring(it * 2, it * 2 + 2).toInt(16).toByte() } }.getOrNull()
}
