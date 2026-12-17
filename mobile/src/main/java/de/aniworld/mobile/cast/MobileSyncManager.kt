package de.aniworld.mobile.cast

import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import de.aniworld.tv.data.local.LocalStorage
import de.aniworld.tv.data.sync.WatchSync
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/** Das eine Gerät (PC oder Fernseher), mit dem das Handy Verlauf und Merkliste abgleicht. */
data class SyncPartner(
    val tvId: String,
    val name: String,
    val hostAddress: String,
    val port: Int
)

data class SyncUiState(
    val partner: SyncPartner? = null,
    val isRunning: Boolean = false,
    /** Zeitpunkt des letzten erfolgreichen Abgleichs (0 = noch nie). */
    val lastSyncAt: Long = 0L,
    val message: String? = null,
    val isError: Boolean = false
)

/**
 * Gleicht gesehene Folgen, "Weiterschauen" und Merkliste im WLAN mit genau einem ausgewählten Gerät ab.
 * Andere Geräte mit ABI TV (z. B. bei Freunden) werden nie angesprochen: Vor dem Senden muss das Gerät
 * mit der gespeicherten Kennung antworten, und nur dort gilt das Kopplungs-Token.
 */
@OptIn(FlowPreview::class)
object MobileSyncManager {

    private const val TAG = "MobileSync"

    /** Ab dieser Protokollversion kennt der PC bzw. Fernseher /sync (ABI TV mit Abgleich). */
    const val PROTOCOL_SYNC = 4

    private const val PREFS_NAME = "aniworld_mobile_sync"
    private const val KEY_ID = "sync_tv_id"
    private const val KEY_NAME = "sync_tv_name"
    private const val KEY_HOST = "sync_tv_host"
    private const val KEY_PORT = "sync_tv_port"
    private const val KEY_LAST_SYNC = "last_sync_at"

    /** Solange die App offen ist, regelmäßig nachsehen, ob am PC weitergeschaut wurde. */
    private const val PERIODIC_MS = 90_000L
    /** Nach einer Änderung am Handy kurz warten (beim Schauen wird alle paar Sekunden gespeichert). */
    private const val EDIT_DEBOUNCE_MS = 20_000L

    private enum class Trigger(val allowScan: Boolean) {
        /** App kommt in den Vordergrund. */
        OPEN(true),
        /** Knopf "Jetzt abgleichen" oder neues Gerät gewählt. */
        MANUAL(true),
        PERIODIC(false),
        EDIT(false),
        /** App geht in den Hintergrund und hat noch nicht abgeglichene Änderungen. */
        HIDE(false)
    }

    private sealed interface Outcome {
        data object Done : Outcome
        data class Failed(val message: String) : Outcome
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val jsonType = "application/json".toMediaType()

    // Der ganze Verlauf kann einige hundert KB groß sein: großzügigere Zeiten als bei den Steuerbefehlen
    private val client = OkHttpClient.Builder()
        .connectTimeout(2500, TimeUnit.MILLISECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    private val _state = MutableStateFlow(SyncUiState())
    val state = _state.asStateFlow()

    private var appContext: Context? = null
    private var periodicJob: Job? = null

    // Änderungen am Handy zählen; abgeglichen ist, was beim letzten erfolgreichen Senden schon gezählt war
    private val editCount = AtomicLong(0L)
    private val syncedEditCount = AtomicLong(0L)

    private val prefs: SharedPreferences?
        get() = appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun init(context: Context) {
        if (appContext != null) return
        appContext = context.applicationContext
        val p = prefs ?: return
        val tvId = p.getString(KEY_ID, null)
        val partner = if (tvId.isNullOrEmpty()) null else SyncPartner(
            tvId = tvId,
            name = p.getString(KEY_NAME, null) ?: "Gerät",
            hostAddress = p.getString(KEY_HOST, null).orEmpty(),
            port = p.getInt(KEY_PORT, MobileCastManager.DEFAULT_PORT)
        )
        _state.value = SyncUiState(partner = partner, lastSyncAt = p.getLong(KEY_LAST_SYNC, 0L))

        scope.launch { LocalStorage.localEdits.collect { editCount.incrementAndGet() } }
        scope.launch { LocalStorage.localEdits.debounce(EDIT_DEBOUNCE_MS).collect { sync(Trigger.EDIT) } }
    }

    /** Die App ist sichtbar: sofort abgleichen und danach regelmäßig. */
    fun onAppVisible() {
        if (_state.value.partner == null) return
        periodicJob?.cancel()
        periodicJob = scope.launch {
            sync(Trigger.OPEN)
            while (isActive) {
                delay(PERIODIC_MS)
                sync(Trigger.PERIODIC)
            }
        }
    }

    fun onAppHidden() {
        periodicJob?.cancel()
        periodicJob = null
        if (hasUnsyncedEdits()) scope.launch { sync(Trigger.HIDE) }
    }

    fun syncNow() {
        scope.launch { sync(Trigger.MANUAL) }
    }

    /**
     * Gerät aus der Liste als Sync-Gerät wählen. Ist das Handy dort noch nicht gekoppelt,
     * wird erst der Code angefordert (die Einstellungen zeigen das Eingabefeld).
     */
    fun choose(device: CastDevice) {
        scope.launch {
            _state.update { it.copy(message = "Verbinde mit ${device.name} …", isError = false) }
            val info = MobileCastManager.probeAt(device.hostAddress, device.port)
            when {
                info == null -> fail("${device.name} antwortet nicht. Ist ABI TV dort geöffnet?")
                info.tvId.isEmpty() || info.protocol < 2 ->
                    fail("Auf ${info.name} läuft eine zu alte ABI-TV-Version. Bitte dort aktualisieren.")
                MobileCastManager.hasValidPairing(info) -> select(info)
                else -> {
                    _state.update { it.copy(message = null) }
                    MobileCastManager.requestPairing(info) { paired -> select(paired) }
                }
            }
        }
    }

    /** Abgleich ausschalten; das Gerät bleibt gekoppelt (z. B. zum Abspielen). */
    fun clear() {
        periodicJob?.cancel()
        periodicJob = null
        prefs?.edit()
            ?.remove(KEY_ID)?.remove(KEY_NAME)?.remove(KEY_HOST)?.remove(KEY_PORT)?.remove(KEY_LAST_SYNC)
            ?.apply()
        _state.value = SyncUiState()
    }

    private fun select(device: CastDevice) {
        val partner = SyncPartner(device.tvId, device.name, device.hostAddress, device.port)
        savePartner(partner)
        prefs?.edit()?.remove(KEY_LAST_SYNC)?.apply()
        _state.value = SyncUiState(partner = partner)
        Log.i(TAG, "Sync-Gerät gewählt: ${device.name} (${device.tvId})")
        onAppVisible()
    }

    private fun savePartner(partner: SyncPartner) {
        prefs?.edit()
            ?.putString(KEY_ID, partner.tvId)
            ?.putString(KEY_NAME, partner.name)
            ?.putString(KEY_HOST, partner.hostAddress)
            ?.putInt(KEY_PORT, partner.port)
            ?.apply()
    }

    private fun fail(message: String) {
        _state.update { it.copy(message = message, isError = true) }
    }

    private fun hasUnsyncedEdits(): Boolean = editCount.get() != syncedEditCount.get()

    private suspend fun sync(trigger: Trigger) {
        val partner = _state.value.partner ?: return
        if (trigger == Trigger.EDIT && !hasUnsyncedEdits()) return
        // Läuft schon ein Abgleich, übernimmt der die Änderungen bzw. der nächste Durchgang
        if (!mutex.tryLock()) return
        var again = false
        try {
            _state.update { it.copy(isRunning = true) }
            when (val outcome = runSync(partner, trigger)) {
                Outcome.Done -> {
                    val now = System.currentTimeMillis()
                    prefs?.edit()?.putLong(KEY_LAST_SYNC, now)?.apply()
                    _state.update { it.copy(lastSyncAt = now, message = null, isError = false) }
                    again = hasUnsyncedEdits()
                }
                is Outcome.Failed -> {
                    Log.i(TAG, "Abgleich ($trigger) nicht möglich: ${outcome.message}")
                    _state.update { it.copy(message = outcome.message, isError = trigger == Trigger.MANUAL) }
                }
            }
        } finally {
            _state.update { it.copy(isRunning = false) }
            mutex.unlock()
        }
        // Während des Abgleichs geändert: gleich noch einmal, damit das Sync-Gerät es auch hat
        if (again) sync(Trigger.EDIT)
    }

    private suspend fun runSync(partner: SyncPartner, trigger: Trigger): Outcome {
        val token = MobileCastManager.tokenForTvId(partner.tvId)
            ?: return Outcome.Failed("Nicht mehr mit ${partner.name} gekoppelt. Bitte das Gerät neu wählen.")
        if (!isOnLocalNetwork()) {
            return Outcome.Failed("Kein WLAN – abgeglichen wird, sobald das Handy im WLAN ist.")
        }
        val device = locate(partner, trigger.allowScan)
            ?: return Outcome.Failed("${partner.name} nicht gefunden. Ist ABI TV dort geöffnet und im selben WLAN?")
        if (device.protocol < PROTOCOL_SYNC) {
            return Outcome.Failed("Auf ${partner.name} läuft eine ältere ABI-TV-Version ohne Abgleich. Bitte dort aktualisieren.")
        }
        // Vorher fragen, ob die Kopplung noch gilt: Ein großer Verlauf an ein Gerät, das uns nicht mehr kennt,
        // endet sonst in einem Verbindungsabbruch statt in einer klaren Meldung
        if (!MobileCastManager.hasValidPairing(device)) {
            return Outcome.Failed("${partner.name} kennt die Kopplung nicht mehr. Bitte das Gerät neu wählen.")
        }
        if (device.hostAddress != partner.hostAddress || device.port != partner.port || device.name != partner.name) {
            val moved = partner.copy(name = device.name, hostAddress = device.hostAddress, port = device.port)
            savePartner(moved)
            _state.update { it.copy(partner = moved) }
        }

        val editsAtExport = editCount.get()
        val body = WatchSync.toJson(LocalStorage.exportSyncState())
        val request = Request.Builder()
            .url("http://${device.hostAddress}:${device.port}/sync")
            .header("Authorization", "Bearer $token")
            .post(body.toRequestBody(jsonType))
            .build()

        return try {
            client.newCall(request).execute().use { res ->
                when {
                    res.code == 401 -> {
                        MobileCastManager.forgetToken(partner.tvId)
                        Outcome.Failed("${partner.name} kennt die Kopplung nicht mehr. Bitte das Gerät neu wählen.")
                    }
                    !res.isSuccessful -> Outcome.Failed("Abgleich mit ${partner.name} fehlgeschlagen (${res.code}).")
                    else -> {
                        val merged = WatchSync.fromJson(res.body?.string().orEmpty())
                            ?: return@use Outcome.Failed("Ungültige Antwort von ${partner.name}.")
                        LocalStorage.applySyncState(merged)
                        syncedEditCount.set(editsAtExport)
                        Log.i(TAG, "Abgeglichen mit ${partner.name}: ${merged.watched.size} gesehene Folgen")
                        Outcome.Done
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Abgleich mit ${partner.name} fehlgeschlagen", e)
            Outcome.Failed("${partner.name} nicht erreichbar.")
        }
    }

    /**
     * Findet das gewählte Gerät: erst unter der letzten Adresse, dann unter den gefundenen Geräten,
     * zuletzt (nur wenn erlaubt) per Suche im WLAN. Es zählt nur ein Gerät mit genau dieser Kennung –
     * hat im fremden WLAN ein anderes Gerät dieselbe Adresse, wird es übergangen.
     */
    private suspend fun locate(partner: SyncPartner, allowScan: Boolean): CastDevice? {
        if (partner.hostAddress.isNotEmpty()) {
            MobileCastManager.probeAt(partner.hostAddress, partner.port)
                ?.takeIf { it.tvId == partner.tvId }
                ?.let { return it }
        }
        val known = MobileCastManager.discoveredDevices.value
            .filter { it.tvId == partner.tvId && (it.hostAddress != partner.hostAddress || it.port != partner.port) }
        for (candidate in known) {
            MobileCastManager.probeAt(candidate.hostAddress, candidate.port)
                ?.takeIf { it.tvId == partner.tvId }
                ?.let { return it }
        }
        if (!allowScan) return null
        return MobileCastManager.findDeviceById(partner.tvId)
    }

    /** Abgleich nur im WLAN (oder per Kabel): über Mobilfunk gibt es weder PC noch Fernseher. */
    @Suppress("DEPRECATION")
    private fun isOnLocalNetwork(): Boolean {
        val cm = appContext?.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        return runCatching {
            cm.allNetworks.any { network ->
                val caps = cm.getNetworkCapabilities(network) ?: return@any false
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            }
        }.getOrDefault(true)
    }
}
