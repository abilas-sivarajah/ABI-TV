import Foundation
import Combine

/// Das eine Gerät (PC oder Fernseher), mit dem das iPhone Verlauf und Merkliste abgleicht.
public struct SyncPartner: Codable, Equatable, Sendable {
    public var tvId: String
    public var name: String
    public var hostAddress: String
    public var port: Int
}

/// Gleicht gesehene Folgen, "Weiterschauen" und Merkliste im WLAN mit genau einem ausgewählten Gerät ab.
/// Andere Geräte mit ABI TV (z. B. bei Freunden) werden nie angesprochen: Vor dem Senden muss das Gerät
/// mit der gespeicherten Kennung antworten, und nur dort gilt das Kopplungs-Token.
/// Entspricht `MobileSyncManager.kt` auf Android.
@MainActor
public final class IosSyncManager: ObservableObject {
    public static let shared = IosSyncManager()

    /// Ab dieser Protokollversion kennt der PC bzw. Fernseher /sync (ABI TV mit Abgleich).
    public nonisolated static let protocolSync = 4

    private static let prefsSuite = "aniworld_mobile_sync"
    private static let keyId = "sync_tv_id"
    private static let keyName = "sync_tv_name"
    private static let keyHost = "sync_tv_host"
    private static let keyPort = "sync_tv_port"
    private static let keyLastSync = "last_sync_at"

    /// Solange die App offen ist, regelmäßig nachsehen, ob am PC weitergeschaut wurde.
    private static let periodicNs: UInt64 = 90_000_000_000
    /// Nach einer Änderung am iPhone kurz warten (beim Schauen wird alle paar Sekunden gespeichert).
    private static let editDebounceSeconds = 20

    private enum Trigger {
        /// App kommt in den Vordergrund oder der Player wurde geschlossen.
        case open
        /// Knopf "Jetzt abgleichen" oder neues Gerät gewählt.
        case manual
        case periodic
        case edit
        /// App geht in den Hintergrund und hat noch nicht abgeglichene Änderungen.
        case hide

        var allowScan: Bool { self == .open || self == .manual }
    }

    @Published public private(set) var partner: SyncPartner?
    @Published public private(set) var isRunning = false
    /// Zeitpunkt des letzten erfolgreichen Abgleichs (nil = noch nie).
    @Published public private(set) var lastSyncAt: Date?
    @Published public private(set) var message: String?
    @Published public private(set) var isError = false

    private let prefs: UserDefaults
    private let session: URLSession
    private var periodicTask: Task<Void, Never>?
    private var cancellables: Set<AnyCancellable> = []
    private var started = false

    // Änderungen am iPhone zählen; abgeglichen ist, was beim letzten erfolgreichen Senden schon gezählt war
    private var editCount = 0
    private var syncedEditCount = 0

    private var castManager: IosCastManager { IosCastManager.shared }
    private var storage: LocalStorage { LocalStorage.shared }

    private init() {
        self.prefs = UserDefaults(suiteName: Self.prefsSuite) ?? .standard
        // Der ganze Verlauf kann einige hundert KB groß sein: großzügigere Zeiten als bei den Steuerbefehlen
        let cfg = URLSessionConfiguration.ephemeral
        cfg.timeoutIntervalForRequest = 20
        cfg.timeoutIntervalForResource = 30
        self.session = URLSession(configuration: cfg)

        if let tvId = prefs.string(forKey: Self.keyId), !tvId.isEmpty {
            let port = prefs.object(forKey: Self.keyPort) != nil ? prefs.integer(forKey: Self.keyPort) : IosCastManager.defaultPort
            partner = SyncPartner(
                tvId: tvId,
                name: prefs.string(forKey: Self.keyName) ?? "Gerät",
                hostAddress: prefs.string(forKey: Self.keyHost) ?? "",
                port: port
            )
        }
        let last = prefs.double(forKey: Self.keyLastSync)
        lastSyncAt = last > 0 ? Date(timeIntervalSince1970: last) : nil
    }

    /// Einmal beim App-Start: Änderungen am iPhone beobachten.
    public func start() {
        guard !started else { return }
        started = true
        storage.localEdits
            .receive(on: DispatchQueue.main)
            .sink { [weak self] in self?.editCount += 1 }
            .store(in: &cancellables)
        storage.localEdits
            .debounce(for: .seconds(Self.editDebounceSeconds), scheduler: DispatchQueue.main)
            .sink { [weak self] in
                Task { await self?.sync(.edit) }
            }
            .store(in: &cancellables)
    }

    /// Die App ist sichtbar: sofort abgleichen und danach regelmäßig.
    public func onAppVisible() {
        guard partner != nil else { return }
        periodicTask?.cancel()
        periodicTask = Task { [weak self] in
            await self?.sync(.open)
            while !Task.isCancelled {
                try? await Task.sleep(nanoseconds: Self.periodicNs)
                if Task.isCancelled { break }
                await self?.sync(.periodic)
            }
        }
    }

    public func onAppHidden() {
        periodicTask?.cancel()
        periodicTask = nil
        if hasUnsyncedEdits {
            Task { await sync(.hide) }
        }
    }

    /// Nach dem Schließen des Players: den neuen Stand gleich abgeben.
    public func onPlayerClosed() {
        guard partner != nil else { return }
        Task { await sync(.open) }
    }

    public func syncNow() {
        Task { await sync(.manual) }
    }

    /// Gerät aus der Liste als Sync-Gerät wählen. Ist das iPhone dort noch nicht gekoppelt,
    /// wird erst der Code angefordert (die Einstellungen zeigen das Eingabefeld).
    public func choose(_ device: CastDevice) {
        message = "Verbinde mit \(device.name) …"
        isError = false
        Task {
            guard let info = await castManager.probeAt(hostAddress: device.hostAddress, port: device.port) else {
                fail("\(device.name) antwortet nicht. Ist ABI TV dort geöffnet?")
                return
            }
            if info.tvId.isEmpty || info.protocol < 2 {
                fail("Auf \(info.name) läuft eine zu alte ABI-TV-Version. Bitte dort aktualisieren.")
            } else if await castManager.hasValidPairing(info) {
                select(info)
            } else {
                message = nil
                castManager.requestPairing(info, forSync: true)
            }
        }
    }

    /// Als Sync-Gerät übernehmen (nach der Auswahl bzw. nach dem Koppeln).
    public func select(_ device: CastDevice) {
        let chosen = SyncPartner(tvId: device.tvId, name: device.name, hostAddress: device.hostAddress, port: device.port)
        savePartner(chosen)
        prefs.removeObject(forKey: Self.keyLastSync)
        partner = chosen
        lastSyncAt = nil
        message = nil
        isError = false
        onAppVisible()
    }

    /// Abgleich ausschalten; das Gerät bleibt gekoppelt (z. B. zum Abspielen).
    public func clear() {
        periodicTask?.cancel()
        periodicTask = nil
        for key in [Self.keyId, Self.keyName, Self.keyHost, Self.keyPort, Self.keyLastSync] {
            prefs.removeObject(forKey: key)
        }
        partner = nil
        lastSyncAt = nil
        message = nil
        isError = false
    }

    // MARK: - Abgleich

    private var hasUnsyncedEdits: Bool { editCount != syncedEditCount }

    private func fail(_ text: String) {
        message = text
        isError = true
    }

    private func savePartner(_ p: SyncPartner) {
        prefs.set(p.tvId, forKey: Self.keyId)
        prefs.set(p.name, forKey: Self.keyName)
        prefs.set(p.hostAddress, forKey: Self.keyHost)
        prefs.set(p.port, forKey: Self.keyPort)
    }

    private func sync(_ trigger: Trigger) async {
        guard let current = partner else { return }
        if trigger == .edit && !hasUnsyncedEdits { return }
        // Läuft schon ein Abgleich, übernimmt der die Änderungen bzw. der nächste Durchgang
        guard !isRunning else { return }
        isRunning = true
        let failure = await runSync(current, trigger: trigger)
        isRunning = false

        if let failure {
            message = failure
            isError = trigger == .manual
            return
        }
        let now = Date()
        prefs.set(now.timeIntervalSince1970, forKey: Self.keyLastSync)
        lastSyncAt = now
        message = nil
        isError = false
        // Während des Abgleichs geändert: gleich noch einmal, damit das Sync-Gerät es auch hat
        if hasUnsyncedEdits { await sync(.edit) }
    }

    /// Gibt nil zurück, wenn der Abgleich geklappt hat, sonst den Grund.
    private func runSync(_ current: SyncPartner, trigger: Trigger) async -> String? {
        guard let token = castManager.tokenForTvId(current.tvId) else {
            return "Nicht mehr mit \(current.name) gekoppelt. Bitte das Gerät neu wählen."
        }
        guard IosCastManager.hasLocalNetwork() else {
            return "Kein WLAN – abgeglichen wird, sobald das iPhone im WLAN ist."
        }
        guard let device = await locate(current, allowScan: trigger.allowScan) else {
            return "\(current.name) nicht gefunden. Ist ABI TV dort geöffnet und im selben WLAN?"
        }
        guard device.protocol >= Self.protocolSync else {
            return "Auf \(current.name) läuft eine ältere ABI-TV-Version ohne Abgleich. Bitte dort aktualisieren."
        }
        // Vorher fragen, ob die Kopplung noch gilt: Ein großer Verlauf an ein Gerät, das uns nicht mehr kennt,
        // endet sonst in einem Verbindungsabbruch statt in einer klaren Meldung
        guard await castManager.hasValidPairing(device) else {
            return "\(current.name) kennt die Kopplung nicht mehr. Bitte das Gerät neu wählen."
        }
        if device.hostAddress != current.hostAddress || device.port != current.port || device.name != current.name {
            let moved = SyncPartner(tvId: current.tvId, name: device.name, hostAddress: device.hostAddress, port: device.port)
            savePartner(moved)
            partner = moved
        }

        let editsAtExport = editCount
        guard let body = WatchSync.toJson(storage.exportSyncState()),
              let url = URL(string: "http://\(device.hostAddress):\(device.port)/sync") else {
            return "Abgleich konnte nicht vorbereitet werden."
        }
        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        req.httpBody = body

        do {
            let (data, resp) = try await session.data(for: req)
            let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
            if code == 401 {
                castManager.forgetToken(current.tvId)
                return "\(current.name) kennt die Kopplung nicht mehr. Bitte das Gerät neu wählen."
            }
            guard (200..<300).contains(code) else {
                return "Abgleich mit \(current.name) fehlgeschlagen (\(code))."
            }
            guard let merged = WatchSync.fromJson(data) else {
                return "Ungültige Antwort von \(current.name)."
            }
            storage.applySyncState(merged)
            syncedEditCount = editsAtExport
            return nil
        } catch {
            return "\(current.name) nicht erreichbar."
        }
    }

    /// Findet das gewählte Gerät: erst unter der letzten Adresse, dann unter den gefundenen Geräten,
    /// zuletzt (nur wenn erlaubt) per Suche im WLAN. Es zählt nur ein Gerät mit genau dieser Kennung –
    /// hat im fremden WLAN ein anderes Gerät dieselbe Adresse, wird es übergangen.
    private func locate(_ current: SyncPartner, allowScan: Bool) async -> CastDevice? {
        if !current.hostAddress.isEmpty,
           let found = await castManager.probeAt(hostAddress: current.hostAddress, port: current.port),
           found.tvId == current.tvId {
            return found
        }
        let known = castManager.discoveredDevices.filter {
            $0.tvId == current.tvId && ($0.hostAddress != current.hostAddress || $0.port != current.port)
        }
        for candidate in known {
            if let found = await castManager.probeAt(hostAddress: candidate.hostAddress, port: candidate.port),
               found.tvId == current.tvId {
                return found
            }
        }
        guard allowScan else { return nil }
        return await castManager.findDevice(tvId: current.tvId)
    }
}
