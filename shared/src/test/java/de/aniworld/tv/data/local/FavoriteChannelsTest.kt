package de.aniworld.tv.data.local

import de.aniworld.tv.platform.KeyValueStore
import de.aniworld.tv.platform.SecretCodec
import java.util.Base64
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Senderadressen enthalten Zugangsdaten und dürfen nicht lesbar in den Einstellungen stehen. */
class FavoriteChannelsTest {

    private val channel = "http://iptv.example/live/benutzer/geheim/12.ts"
    private val other = "http://iptv.example/live/benutzer/geheim/13.ts"

    @AfterTest
    fun reset() {
        LocalStorage.secretCodec = null
    }

    private fun start(store: MemoryStore, codec: SecretCodec?) {
        LocalStorage.secretCodec = null
        LocalStorage.init(store)
        LocalStorage.secretCodec = codec
        LocalStorage.encryptStoredSecrets()
    }

    @Test
    fun alteKlartextFavoritenWerdenBeimStartVerschluesselt() {
        val store = MemoryStore()
        store.putStringSet("live_favorite_channels_v1", setOf(channel))

        start(store, TestCodec)

        assertEquals(setOf(channel), LocalStorage.favoriteChannelsFlow.value)
        assertFalse(store.dump().contains("geheim"))
        start(store, TestCodec)
        assertTrue(LocalStorage.isFavoriteChannel(channel))
    }

    @Test
    fun umschaltenSpeichertNurVerschluesselt() {
        val store = MemoryStore()
        start(store, TestCodec)
        assertTrue(LocalStorage.toggleFavoriteChannel(channel))
        assertTrue(LocalStorage.toggleFavoriteChannel(other))
        assertFalse(store.dump().contains("geheim"))

        start(store, TestCodec)
        assertEquals(setOf(channel, other), LocalStorage.favoriteChannelsFlow.value)
        assertFalse(LocalStorage.toggleFavoriteChannel(channel))
        start(store, TestCodec)
        assertEquals(setOf(other), LocalStorage.favoriteChannelsFlow.value)
    }

    @Test
    fun ohneVerschluesselungGehenFavoritenNichtVerloren() {
        val store = MemoryStore()
        start(store, null)
        LocalStorage.toggleFavoriteChannel(channel)
        start(store, null)
        assertEquals(setOf(channel), LocalStorage.favoriteChannelsFlow.value)
    }

    @Test
    fun nichtLesbareFavoritenWerdenNichtUeberschrieben() {
        val store = MemoryStore()
        start(store, TestCodec)
        LocalStorage.toggleFavoriteChannel(channel)

        // Keystore fällt aus: Die Liste sieht leer aus, ein neuer Favorit darf die alte nicht löschen
        val broken = BrokenCodec()
        start(store, broken)
        assertEquals(emptySet(), LocalStorage.favoriteChannelsFlow.value)
        assertTrue(LocalStorage.toggleFavoriteChannel(other))
        assertEquals(setOf(other), LocalStorage.favoriteChannelsFlow.value)

        start(store, TestCodec)
        assertEquals(setOf(channel, other), LocalStorage.favoriteChannelsFlow.value)

        // Entfernen gilt auch für Sender aus der aufgehobenen Liste
        assertFalse(LocalStorage.toggleFavoriteChannel(channel))
        start(store, TestCodec)
        assertEquals(setOf(other), LocalStorage.favoriteChannelsFlow.value)
    }

    @Test
    fun umschaltenLiestNachEinemAusfallErneut() {
        val store = MemoryStore()
        start(store, TestCodec)
        LocalStorage.toggleFavoriteChannel(channel)

        val broken = BrokenCodec()
        start(store, broken)
        broken.works = true
        assertTrue(LocalStorage.toggleFavoriteChannel(other))
        assertEquals(setOf(channel, other), LocalStorage.favoriteChannelsFlow.value)
        start(store, TestCodec)
        assertEquals(setOf(channel, other), LocalStorage.favoriteChannelsFlow.value)
    }

    /** Kann verschlüsseln, aber (noch) nicht entschlüsseln. */
    private class BrokenCodec(var works: Boolean = false) : SecretCodec {
        override fun encrypt(plain: String): String = TestCodec.encrypt(plain)
        override fun decrypt(stored: String): String? = if (works) TestCodec.decrypt(stored) else null
    }

    private object TestCodec : SecretCodec {
        override fun encrypt(plain: String): String = Base64.getEncoder().encodeToString(plain.reversed().toByteArray())
        override fun decrypt(stored: String): String = String(Base64.getDecoder().decode(stored)).reversed()
    }

    private class MemoryStore : KeyValueStore {
        private val values = HashMap<String, Any>()
        fun dump() = values.toString()
        override fun getString(key: String, default: String?) = values[key] as? String ?: default
        override fun putString(key: String, value: String) { values[key] = value }
        override fun getInt(key: String, default: Int) = values[key] as? Int ?: default
        override fun putInt(key: String, value: Int) { values[key] = value }
        override fun getLong(key: String, default: Long) = values[key] as? Long ?: default
        override fun putLong(key: String, value: Long) { values[key] = value }
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String, default: Set<String>) = values[key] as? Set<String> ?: default
        override fun putStringSet(key: String, value: Set<String>) { values[key] = value.toSet() }
    }
}
