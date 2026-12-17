import SwiftUI

/// Einstellungen: genau ein Gerät (PC oder Fernseher) wählen, mit dem gesehene Folgen,
/// "Weiterschauen" und Merkliste abgeglichen werden. Entspricht `SyncSettingsCard.kt` auf Android.
struct SyncSettingsView: View {
    @ObservedObject private var sync = IosSyncManager.shared
    @ObservedObject private var castManager = IosCastManager.shared
    @State private var choosing = false
    @State private var pairingCode = ""

    private var showChooser: Bool { choosing || sync.partner == nil }

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("Abgleich mit PC oder Fernseher")
                .font(.system(size: 13, weight: .bold))
                .foregroundColor(AbiTheme.textSecondary)

            if let partner = sync.partner {
                Text("Gleicht ab mit: \(partner.name)")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundColor(AbiTheme.accentCyan)
                Text(statusText)
                    .font(.system(size: 12))
                    .foregroundColor(statusColor)
            }

            Text("Gesehene Folgen, „Weiterschauen“ und Merkliste werden im WLAN nur mit diesem einen Gerät abgeglichen. Andere Geräte mit ABI TV, z. B. bei Freunden, bleiben außen vor.")
                .font(.system(size: 11))
                .foregroundColor(AbiTheme.textMuted)

            if sync.partner != nil && !choosing {
                Button {
                    sync.syncNow()
                } label: {
                    HStack {
                        if sync.isRunning { ProgressView().tint(AbiTheme.onAccent) }
                        Text(sync.isRunning ? "Gleiche ab …" : "Jetzt abgleichen")
                            .font(.system(size: 13, weight: .bold))
                            .foregroundColor(AbiTheme.onAccent)
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 12)
                    .background(AbiTheme.accentCyan)
                    .clipShape(RoundedRectangle(cornerRadius: 10))
                }
                .buttonStyle(.plain)
                .disabled(sync.isRunning)

                HStack(spacing: 8) {
                    outlinedButton("Anderes Gerät", color: AbiTheme.accentCyan) { choosing = true }
                    outlinedButton("Ausschalten", color: AbiTheme.textSecondary) { sync.clear() }
                }
            }

            if showChooser {
                chooser
            }
        }
        .onChange(of: sync.partner?.tvId) { _ in
            // Nach der Auswahl (auch nach dem Koppeln) die Liste wieder schließen
            choosing = false
        }
        .onAppear {
            if showChooser && castManager.discoveredDevices.isEmpty && !castManager.isSearching {
                castManager.startDiscovery(autoConnect: false)
            }
        }
    }

    // MARK: - Teile

    private var statusText: String {
        if sync.isRunning { return "Gleiche ab …" }
        if let message = sync.message { return message }
        if let last = sync.lastSyncAt { return "Zuletzt abgeglichen: \(Self.format(last))" }
        return "Noch nicht abgeglichen."
    }

    private var statusColor: Color {
        if sync.isError { return AbiTheme.errorRed }
        if sync.message == nil && sync.lastSyncAt != nil { return AbiTheme.accentEmerald }
        return AbiTheme.textSecondary
    }

    @ViewBuilder
    private var chooser: some View {
        HStack {
            Text("GERÄT FÜR DEN ABGLEICH WÄHLEN")
                .font(.system(size: 11, weight: .bold))
                .foregroundColor(AbiTheme.textMuted)
            Spacer()
            Button {
                castManager.startDiscovery(autoConnect: false)
            } label: {
                if castManager.isSearching {
                    ProgressView().tint(AbiTheme.accentCyan)
                } else {
                    Image(systemName: "arrow.clockwise").foregroundColor(AbiTheme.accentCyan)
                }
            }
            .disabled(castManager.isSearching)
        }
        .padding(.top, 4)

        // Nur Geräte mit Kennung: Ohne sie lässt sich der Abgleich nicht an genau ein Gerät binden
        let usable = uniqueByTvId(castManager.discoveredDevices.filter { !$0.tvId.isEmpty })
        if usable.isEmpty {
            Text(castManager.isSearching
                 ? "Suche nach ABI TV im WLAN …"
                 : "Kein Gerät gefunden. Öffne ABI TV auf dem PC oder Fernseher im selben WLAN und suche erneut.")
                .font(.system(size: 12))
                .foregroundColor(AbiTheme.textSecondary)
        } else {
            ForEach(usable) { device in
                deviceRow(device)
            }
        }

        // Meldung beim Wählen (z. B. Gerät antwortet nicht), solange noch kein Gerät gewählt ist
        if sync.partner == nil, let message = sync.message {
            Text(message)
                .font(.system(size: 12))
                .foregroundColor(sync.isError ? AbiTheme.errorRed : AbiTheme.textSecondary)
        }

        if let pairingState = castManager.pairing, pairingState.forSync {
            pairingCard(pairingState)
        }

        if sync.partner != nil {
            Button("Abbrechen") {
                castManager.cancelPairing()
                choosing = false
            }
            .font(.system(size: 13))
            .foregroundColor(AbiTheme.textSecondary)
        }
    }

    private func deviceRow(_ device: CastDevice) -> some View {
        let isSelected = device.tvId == sync.partner?.tvId
        let isPc = device.model.localizedCaseInsensitiveContains("PC") || device.model.localizedCaseInsensitiveContains("Windows")
        let isOld = device.protocol >= 1 && device.protocol < IosSyncManager.protocolSync
        return Button {
            sync.choose(device)
        } label: {
            HStack(spacing: 12) {
                Image(systemName: isPc ? "desktopcomputer" : "tv")
                    .foregroundColor(AbiTheme.accentCyan)
                    .frame(width: 24)
                VStack(alignment: .leading, spacing: 2) {
                    Text(device.name)
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundColor(AbiTheme.textPrimary)
                    Text(verbatim: isOld ? "\(device.hostAddress) · ältere Version ohne Abgleich" : device.hostAddress)
                        .font(.system(size: 12))
                        .foregroundColor(AbiTheme.textMuted)
                }
                Spacer()
                if isSelected {
                    Image(systemName: "checkmark").foregroundColor(AbiTheme.accentCyan)
                }
            }
            .padding(12)
            .background(isSelected ? AbiTheme.accentCyan.opacity(0.15) : AbiTheme.bgSurface)
            .clipShape(RoundedRectangle(cornerRadius: 10))
            .overlay(
                RoundedRectangle(cornerRadius: 10)
                    .stroke(isSelected ? AbiTheme.accentCyan : Color.clear, lineWidth: 1)
            )
        }
        .buttonStyle(.plain)
    }

    private func pairingCard(_ state: PairingUiState) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("Mit \(state.device.name) koppeln")
                .font(.system(size: 15, weight: .bold))
                .foregroundColor(AbiTheme.textPrimary)
            Text("Auf dem Gerät erscheint oben rechts ein 6-stelliger Code. Gib ihn hier ein.")
                .font(.system(size: 12))
                .foregroundColor(AbiTheme.textSecondary)

            HStack(spacing: 10) {
                TextField("123456", text: $pairingCode)
                    .keyboardType(.numberPad)
                    .padding(10)
                    .background(AbiTheme.bgSurface)
                    .foregroundColor(AbiTheme.textPrimary)
                    .clipShape(RoundedRectangle(cornerRadius: 8))
                    .onChange(of: pairingCode) { val in
                        pairingCode = String(val.filter { $0.isNumber }.prefix(6))
                    }
                Button {
                    castManager.submitPairingCode(pairingCode)
                } label: {
                    Text(state.isBusy ? "..." : "Koppeln")
                        .font(.system(size: 14, weight: .bold))
                        .foregroundColor(AbiTheme.onAccent)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 10)
                        .background(AbiTheme.accentCyan)
                        .clipShape(RoundedRectangle(cornerRadius: 8))
                }
                .buttonStyle(.plain)
                .disabled(pairingCode.count != 6 || state.isBusy)
            }

            if let err = state.error {
                Text(err)
                    .font(.system(size: 12))
                    .foregroundColor(AbiTheme.errorRed)
            }

            HStack {
                Spacer()
                Button("Abbrechen") {
                    castManager.cancelPairing()
                    pairingCode = ""
                }
                .foregroundColor(AbiTheme.textSecondary)
                Button("Neuen Code anfordern") {
                    pairingCode = ""
                    castManager.requestPairing(state.device, forSync: true)
                }
                .foregroundColor(AbiTheme.accentCyan)
                .disabled(state.isBusy)
            }
            .font(.system(size: 13))
        }
        .padding(14)
        .background(AbiTheme.bgSurface)
        .clipShape(RoundedRectangle(cornerRadius: 12))
        .overlay(
            RoundedRectangle(cornerRadius: 12)
                .stroke(AbiTheme.accentCyan, lineWidth: 1.5)
        )
    }

    private func outlinedButton(_ title: String, color: Color, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title)
                .font(.system(size: 13, weight: .semibold))
                .foregroundColor(color)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 10)
                .overlay(
                    RoundedRectangle(cornerRadius: 10)
                        .stroke(color.opacity(0.6), lineWidth: 1)
                )
        }
        .buttonStyle(.plain)
    }

    private func uniqueByTvId(_ devices: [CastDevice]) -> [CastDevice] {
        var seen = Set<String>()
        return devices.filter { seen.insert($0.tvId).inserted }
    }

    private static func format(_ date: Date) -> String {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "de_DE")
        formatter.dateFormat = Calendar.current.isDateInToday(date) ? "'heute' HH:mm" : "dd.MM. HH:mm"
        return formatter.string(from: date)
    }
}
