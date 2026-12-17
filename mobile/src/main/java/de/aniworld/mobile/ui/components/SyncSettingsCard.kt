package de.aniworld.mobile.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.aniworld.mobile.cast.CastDevice
import de.aniworld.mobile.cast.MobileCastManager
import de.aniworld.mobile.cast.MobileSyncManager
import de.aniworld.mobile.ui.theme.AccentCyan
import de.aniworld.mobile.ui.theme.AccentEmerald
import de.aniworld.mobile.ui.theme.BgElevated
import de.aniworld.mobile.ui.theme.BgPrimary
import de.aniworld.mobile.ui.theme.BgSurface
import de.aniworld.mobile.ui.theme.TextMuted
import de.aniworld.mobile.ui.theme.TextPrimary
import de.aniworld.mobile.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Einstellungen: genau ein Gerät (PC oder Fernseher) wählen, mit dem gesehene Folgen,
 * "Weiterschauen" und Merkliste abgeglichen werden.
 */
@Composable
fun SyncSettingsCard() {
    val context = LocalContext.current
    val sync by MobileSyncManager.state.collectAsState()
    val discovered by MobileCastManager.discoveredDevices.collectAsState()
    val isSearching by MobileCastManager.isSearching.collectAsState()
    val pairing by MobileCastManager.pairing.collectAsState()
    val partner = sync.partner

    var choosing by remember { mutableStateOf(false) }
    // Nach der Auswahl (auch nach dem Koppeln) die Liste wieder schließen
    LaunchedEffect(partner?.tvId) { choosing = false }
    val showChooser = choosing || partner == null
    LaunchedEffect(showChooser) {
        if (showChooser && discovered.isEmpty() && !isSearching) MobileCastManager.startDiscovery(context, autoConnect = false)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(BgSurface)
            .padding(16.dp)
    ) {
        Column {
            Text(text = "🔄 Abgleich mit PC oder Fernseher", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(4.dp))

            if (partner != null) {
                Text(
                    text = "Gleicht ab mit: ${partner.name}",
                    color = AccentCyan,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                val statusText = when {
                    sync.isRunning -> "Gleiche ab …"
                    sync.message != null -> sync.message
                    sync.lastSyncAt > 0L -> "Zuletzt abgeglichen: ${formatSyncTime(sync.lastSyncAt)}"
                    else -> "Noch nicht abgeglichen."
                }
                Text(
                    text = statusText.orEmpty(),
                    color = when {
                        sync.isError -> Color(0xFFFF5252)
                        sync.message == null && sync.lastSyncAt > 0L -> AccentEmerald
                        else -> TextSecondary
                    },
                    fontSize = 12.sp,
                    lineHeight = 16.sp
                )
            }
            Text(
                text = "Gesehene Folgen, „Weiterschauen“ und Merkliste werden im WLAN nur mit diesem einen Gerät " +
                    "abgeglichen. Andere Geräte mit ABI TV, z. B. bei Freunden, bleiben außen vor.",
                color = TextMuted,
                fontSize = 12.sp,
                lineHeight = 16.sp
            )

            if (partner != null && !choosing) {
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = { MobileSyncManager.syncNow() },
                    enabled = !sync.isRunning,
                    colors = ButtonDefaults.buttonColors(containerColor = AccentCyan),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (sync.isRunning) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = BgPrimary, strokeWidth = 2.dp)
                    } else {
                        Text("Jetzt abgleichen", color = Color(0xFF060911), fontWeight = FontWeight.Bold)
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { choosing = true }, modifier = Modifier.weight(1f)) {
                        Text("Anderes Gerät", color = AccentCyan, fontSize = 13.sp)
                    }
                    OutlinedButton(onClick = { MobileSyncManager.clear() }, modifier = Modifier.weight(1f)) {
                        Text("Ausschalten", color = TextSecondary, fontSize = 13.sp)
                    }
                }
            }

            if (showChooser) {
                Spacer(modifier = Modifier.height(12.dp))
                SyncDeviceChooser(
                    devices = discovered,
                    selectedTvId = partner?.tvId,
                    isSearching = isSearching,
                    onSearch = { MobileCastManager.startDiscovery(context, autoConnect = false) },
                    onChoose = { MobileSyncManager.choose(it) }
                )
                // Meldung beim Wählen (z. B. Gerät antwortet nicht), solange noch kein Gerät gewählt ist
                if (partner == null) {
                    sync.message?.let { message ->
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = message,
                            color = if (sync.isError) Color(0xFFFF5252) else TextSecondary,
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                    }
                }
                pairing?.takeIf { it.afterPairing != null }?.let { state ->
                    Spacer(modifier = Modifier.height(10.dp))
                    PairingCard(state)
                }
                if (partner != null) {
                    TextButton(onClick = {
                        MobileCastManager.cancelPairing()
                        choosing = false
                    }) {
                        Text("Abbrechen", color = TextSecondary, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun SyncDeviceChooser(
    devices: List<CastDevice>,
    selectedTvId: String?,
    isSearching: Boolean,
    onSearch: () -> Unit,
    onChoose: (CastDevice) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = "GERÄT FÜR DEN ABGLEICH WÄHLEN", color = TextMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        IconButton(onClick = onSearch, enabled = !isSearching) {
            if (isSearching) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), color = AccentCyan, strokeWidth = 2.dp)
            } else {
                Icon(Icons.Default.Refresh, contentDescription = "Erneut suchen", tint = AccentCyan)
            }
        }
    }

    // Nur Geräte mit Kennung: Ohne sie lässt sich der Abgleich nicht an genau ein Gerät binden
    val usable = devices.filter { it.tvId.isNotEmpty() }.distinctBy { it.tvId }
    if (usable.isEmpty()) {
        Text(
            text = if (isSearching) "Suche nach ABI TV im WLAN …" else
                "Kein Gerät gefunden. Öffne ABI TV auf dem PC oder Fernseher im selben WLAN und suche erneut.",
            color = TextSecondary,
            fontSize = 12.sp,
            lineHeight = 16.sp
        )
        return
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        usable.forEach { device ->
            val isSelected = device.tvId == selectedTvId
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isSelected) AccentCyan.copy(alpha = 0.15f) else BgElevated)
                    .then(if (isSelected) Modifier.border(1.dp, AccentCyan, RoundedCornerShape(10.dp)) else Modifier)
                    .clickable { onChoose(device) }
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (device.model.contains("PC", ignoreCase = true) ||
                        device.model.contains("Windows", ignoreCase = true)
                    ) Icons.Default.Computer else Icons.Default.Tv,
                    contentDescription = null,
                    tint = AccentCyan,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = device.name, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(
                        text = if (device.protocol in 1 until MobileSyncManager.PROTOCOL_SYNC) {
                            "${device.hostAddress} · ältere Version ohne Abgleich"
                        } else {
                            device.hostAddress
                        },
                        color = TextMuted,
                        fontSize = 12.sp
                    )
                }
                if (isSelected) Icon(Icons.Default.Check, contentDescription = "Ausgewählt", tint = AccentCyan)
            }
        }
    }
}

private fun formatSyncTime(at: Long): String {
    val then = Calendar.getInstance().apply { timeInMillis = at }
    val now = Calendar.getInstance()
    val sameDay = then.get(Calendar.YEAR) == now.get(Calendar.YEAR) &&
        then.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR)
    val pattern = if (sameDay) "'heute' HH:mm" else "dd.MM. HH:mm"
    return SimpleDateFormat(pattern, Locale.GERMANY).format(Date(at))
}
