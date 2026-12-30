import AVFAudio
import ComposeApp
import Foundation
import QuartzCore
import UIKit
#if canImport(LiveKit)
import LiveKit
#endif

/// Native iOS room-voice host bridging Kotlin `IosVoiceBridge` to `AVAudioSession` + LiveKit.
///
/// - Compiles cleanly under both Xcode (with `LiveKit` SwiftPM package linked) AND Linux `xtool`
///   / DarwinKit (`#if canImport(LiveKit)` guards LiveKit types while preserving full `AVAudioSession`
///   routing, interruption handling, and microphone permission lifecycle).
final class LiveKitBridge: NSObject, IosVoiceHost, @unchecked Sendable {
    static let shared = LiveKitBridge()

    private let session = AVAudioSession.sharedInstance()
    private let audioQueue = DispatchQueue(label: "me.onvo.kmp.voice.session", qos: .userInitiated)
    private var isActive = false
    private var isSpeaking = false
    private var interruptedAt: Date?
    private var restWorkItem: DispatchWorkItem?
    private var observers: [NSObjectProtocol] = []

    #if canImport(LiveKit)
    private var rooms: [Int32: Room] = [:]
    private var delegates: [Int32: BridgeRoomDelegate] = [:]
    private var currentConnection: Int32?
    private var currentCapture: Int32?
    private var localTrack: LocalAudioTrack?
    private var volumes: [String: Double] = [:]
    private var meterRenderer: BridgeAudioMeter?
    #endif

    private override init() {
        super.init()
        observeAudioNotifications()
    }

    deinit {
        observers.forEach { NotificationCenter.default.removeObserver($0) }
    }

    // MARK: - IosVoiceHost

    func startAudio() {
        audioQueue.async { [weak self] in
            guard let self, !self.isActive else { return }
            self.isActive = true
            self.isSpeaking = false
            self.interruptedAt = nil
            try? self.session.setPrefersNoInterruptionsFromSystemAlerts(true)
            if #available(iOS 17.0, *) {
                try? self.session.setPrefersInterruptionOnRouteDisconnect(false)
            }
            try? self.session.setAllowHapticsAndSystemSoundsDuringRecording(true)
            do {
                try self.configureSession(speaking: false)
            } catch {
                self.interruptedAt = Date()
                DispatchQueue.main.async { IosVoiceBridge.shared.emitInterrupted() }
            }
            let output = self.session.currentRoute.outputs.first?.portName
            DispatchQueue.main.async { IosVoiceBridge.shared.emitOutputChanged(name: output) }
        }
    }

    func stopAudio() {
        #if canImport(LiveKit)
        Task { @MainActor in
            if let existing = self.meterRenderer {
                AudioManager.shared.remove(localAudioRenderer: existing)
                self.meterRenderer = nil
            }
        }
        #endif
        audioQueue.async { [weak self] in
            guard let self else { return }
            self.isActive = false
            self.isSpeaking = false
            self.interruptedAt = nil
            self.restWorkItem?.cancel()
            self.restWorkItem = nil
            try? self.session.setActive(false, options: .notifyOthersOnDeactivation)
            try? self.session.setCategory(.ambient)
        }
    }

    func connect(
        connection: Int32,
        url: String,
        token: String,
        callback: any IosVoiceResultCallback
    ) {
        #if canImport(LiveKit)
        Task { @MainActor in
            self.currentConnection = connection
            let delegate = BridgeRoomDelegate(connection: connection) { [weak self] in
                self?.currentConnection == connection
            }
            let room = Room(delegate: delegate)
            self.rooms[connection] = room
            self.delegates[connection] = delegate
            do {
                try await room.connect(
                    url: url,
                    token: token,
                    connectOptions: ConnectOptions(autoSubscribe: true),
                    roomOptions: RoomOptions(
                        defaultAudioCaptureOptions: AudioCaptureOptions(
                            echoCancellation: true,
                            noiseSuppression: true,
                            autoGainControl: true
                        ),
                        adaptiveStream: false,
                        dynacast: false
                    )
                )
                guard self.currentConnection == connection else {
                    await room.disconnect()
                    callback.onFailure(issueCode: "cancelled")
                    return
                }
                self.applyVolumes(to: room)
                delegate.emitRoster(for: room)
                callback.onSuccess()
            } catch {
                self.rooms.removeValue(forKey: connection)
                self.delegates.removeValue(forKey: connection)
                callback.onFailure(issueCode: Self.mapError(error))
            }
        }
        #else
        callback.onFailure(issueCode: "media")
        #endif
    }

    func disconnect(connection: Int32) {
        #if canImport(LiveKit)
        Task { @MainActor in
            if self.currentConnection == connection { self.currentConnection = nil }
            self.delegates.removeValue(forKey: connection)
            guard let room = self.rooms.removeValue(forKey: connection) else { return }
            self.volumes = [:]
            await room.disconnect()
        }
        #endif
    }

    func openMicrophone(
        capture: Int32,
        callback: any IosVoiceResultCallback
    ) {
        #if canImport(LiveKit)
        Task { @MainActor in
            self.currentCapture = capture
            let granted = await AVAudioApplication.requestRecordPermission()
            guard self.currentCapture == capture else {
                callback.onFailure(issueCode: "cancelled")
                return
            }
            guard granted else {
                if self.currentCapture == capture { self.currentCapture = nil }
                callback.onFailure(issueCode: "microphone_denied")
                return
            }
            guard AVAudioSession.sharedInstance().isInputAvailable else {
                if self.currentCapture == capture { self.currentCapture = nil }
                callback.onFailure(issueCode: "microphone_missing")
                return
            }
            do {
                try await self.activateSpeakingSession()
            } catch {
                if self.currentCapture == capture { self.currentCapture = nil }
                callback.onFailure(issueCode: "microphone_busy")
                return
            }
            guard self.currentCapture == capture else {
                callback.onFailure(issueCode: "cancelled")
                return
            }
            if let previous = self.localTrack {
                self.localTrack = nil
                try? await previous.stop()
            }
            guard self.currentCapture == capture else {
                callback.onFailure(issueCode: "cancelled")
                return
            }
            let track = LocalAudioTrack.createTrack(
                options: AudioCaptureOptions(
                    echoCancellation: true,
                    noiseSuppression: true,
                    autoGainControl: true
                )
            )
            self.localTrack = track
            do {
                try await track.start()
                guard self.currentCapture == capture else {
                    if self.localTrack === track { self.localTrack = nil }
                    try? await track.stop()
                    callback.onFailure(issueCode: "cancelled")
                    return
                }
                callback.onSuccess()
            } catch {
                if self.localTrack === track { self.localTrack = nil }
                callback.onFailure(issueCode: "microphone_failed")
            }
        }
        #else
        callback.onFailure(issueCode: "media")
        #endif
    }

    func closeMicrophone(capture: Int32) {
        #if canImport(LiveKit)
        Task { @MainActor in
            guard self.currentCapture == capture else { return }
            self.currentCapture = nil
            if let track = self.localTrack {
                self.localTrack = nil
                try? await track.stop()
            }
        }
        #endif
        audioQueue.async { [weak self] in
            guard let self, self.isSpeaking else { return }
            self.restWorkItem?.cancel()
            let item = DispatchWorkItem { [weak self] in
                guard let self, self.isActive, self.isSpeaking else { return }
                self.isSpeaking = false
                if self.interruptedAt == nil { try? self.configureSession(speaking: false) }
            }
            self.restWorkItem = item
            self.audioQueue.asyncAfter(deadline: .now() + 10.0, execute: item)
        }
    }

    func publish(
        capture: Int32,
        connection: Int32,
        bitrate: Int32,
        callback: any IosVoiceResultCallback
    ) {
        #if canImport(LiveKit)
        Task { @MainActor in
            guard let room = self.rooms[connection],
                  self.currentCapture == capture,
                  let track = self.localTrack else {
                callback.onFailure(issueCode: "cancelled")
                return
            }
            do {
                let options = AudioPublishOptions(
                    encoding: AudioEncoding(maxBitrate: Int(bitrate)),
                    dtx: true
                )
                _ = try await room.localParticipant.publish(audioTrack: track, options: options)
                callback.onSuccess()
            } catch {
                callback.onFailure(issueCode: "send_failed")
            }
        }
        #else
        callback.onFailure(issueCode: "send_failed")
        #endif
    }

    func unpublish(
        connection: Int32,
        callback: any IosVoiceVoidCallback
    ) {
        #if canImport(LiveKit)
        Task { @MainActor in
            if let room = self.rooms[connection] {
                for pub in room.localParticipant.audioTracks {
                    if let localPub = pub as? LocalTrackPublication {
                        try? await room.localParticipant.unpublish(publication: localPub)
                    }
                }
            }
            callback.onComplete()
        }
        #else
        callback.onComplete()
        #endif
    }

    func setVolumes(volumes: [String: KotlinDouble]) {
        #if canImport(LiveKit)
        let mapped = volumes.mapValues { $0.doubleValue }
        Task { @MainActor in
            self.volumes = mapped
            for room in self.rooms.values {
                self.applyVolumes(to: room)
            }
        }
        #endif
    }

    func setMeterEnabled(enabled: Bool) {
        #if canImport(LiveKit)
        Task { @MainActor in
            if let existing = self.meterRenderer {
                AudioManager.shared.remove(localAudioRenderer: existing)
                self.meterRenderer = nil
            }
            if enabled {
                let renderer = BridgeAudioMeter { energy in
                    DispatchQueue.main.async {
                        IosVoiceBridge.shared.emitMeterLevel(level: energy)
                    }
                }
                self.meterRenderer = renderer
                AudioManager.shared.add(localAudioRenderer: renderer)
            }
        }
        #endif
    }

    // MARK: - AVAudioSession Helpers

    private func activateSpeakingSession() async throws {
        try await withCheckedThrowingContinuation { (cont: CheckedContinuation<Void, Error>) in
            audioQueue.async { [weak self] in
                guard let self else {
                    cont.resume(throwing: NSError(domain: "me.onvo.voice", code: -1))
                    return
                }
                self.restWorkItem?.cancel()
                self.isSpeaking = true
                do {
                    try self.configureSession(speaking: true)
                    cont.resume()
                } catch {
                    self.isSpeaking = false
                    cont.resume(throwing: error)
                }
            }
        }
    }

    private func configureSession(speaking: Bool) throws {
        let mixes = session.secondaryAudioShouldBeSilencedHint
        let mixing: AVAudioSession.CategoryOptions = mixes ? [.mixWithOthers] : []
        if speaking {
            try session.setCategory(
                .playAndRecord,
                mode: .voiceChat,
                options: mixing.union([.defaultToSpeaker, .allowBluetooth, .allowBluetoothA2DP, .allowAirPlay])
            )
        } else {
            try session.setCategory(.playback, mode: .default, options: mixing)
        }
        try? session.setPreferredIOBufferDuration(0.02)
        try session.setActive(true)
    }

    private func observeAudioNotifications() {
        let center = NotificationCenter.default
        observers.append(
            center.addObserver(forName: AVAudioSession.interruptionNotification, object: session, queue: nil) { [weak self] note in
                guard let self else { return }
                let info = note.userInfo ?? [:]
                let typeVal = info[AVAudioSessionInterruptionTypeKey] as? UInt
                let optVal = info[AVAudioSessionInterruptionOptionKey] as? UInt ?? 0
                let type = typeVal.flatMap(AVAudioSession.InterruptionType.init)
                let shouldResume = AVAudioSession.InterruptionOptions(rawValue: optVal).contains(.shouldResume)
                self.audioQueue.async {
                    guard self.isActive else { return }
                    if type == .began {
                        if self.interruptedAt == nil {
                            self.interruptedAt = Date()
                            DispatchQueue.main.async { IosVoiceBridge.shared.emitInterrupted() }
                        }
                    } else if type == .ended, let since = self.interruptedAt {
                        try? self.configureSession(speaking: self.isSpeaking)
                        let ms = Int64(max(0, Date().timeIntervalSince(since) * 1000))
                        self.interruptedAt = nil
                        DispatchQueue.main.async { IosVoiceBridge.shared.emitResumed(afterMillis: ms, asAsked: shouldResume) }
                    }
                }
            }
        )
        observers.append(
            center.addObserver(forName: AVAudioSession.routeChangeNotification, object: session, queue: nil) { [weak self] _ in
                guard let self else { return }
                self.audioQueue.async {
                    guard self.isActive else { return }
                    let output = self.session.currentRoute.outputs.first?.portName
                    DispatchQueue.main.async { IosVoiceBridge.shared.emitOutputChanged(name: output) }
                    if self.isSpeaking && !self.session.isInputAvailable {
                        DispatchQueue.main.async { IosVoiceBridge.shared.emitMicrophoneLost(issueCode: "microphone_missing") }
                    }
                }
            }
        )
        observers.append(
            center.addObserver(forName: AVAudioSession.mediaServicesWereResetNotification, object: session, queue: nil) { [weak self] _ in
                guard let self else { return }
                self.audioQueue.async {
                    guard self.isActive else { return }
                    if self.interruptedAt == nil { try? self.configureSession(speaking: self.isSpeaking) }
                    DispatchQueue.main.async { IosVoiceBridge.shared.emitMicrophoneLost(issueCode: "microphone_interrupted") }
                }
            }
        )
    }

    #if canImport(LiveKit)
    @MainActor
    private func applyVolumes(to room: Room) {
        for participant in room.remoteParticipants.values {
            let identity = participant.identity?.stringValue ?? ""
            let gain = Float(volumes[identity] ?? 1.0)
            for pub in participant.audioTracks {
                if let remoteTrack = pub.track as? RemoteAudioTrack {
                    remoteTrack.volume = Double(gain)
                }
            }
        }
    }

    private static func mapError(_ error: Error) -> String {
        let desc = error.localizedDescription.lowercased()
        if desc.contains("token") || desc.contains("unauthorized") || desc.contains("401") { return "access" }
        if desc.contains("signal") || desc.contains("websocket") { return "signal" }
        if desc.contains("offline") || desc.contains("network") { return "offline" }
        return "media"
    }
    #endif
}

#if canImport(LiveKit)
private final class BridgeRoomDelegate: NSObject, RoomDelegate, @unchecked Sendable {
    let connection: Int32
    let isCurrent: @Sendable () -> Bool

    init(connection: Int32, isCurrent: @escaping @Sendable () -> Bool) {
        self.connection = connection
        self.isCurrent = isCurrent
    }

    func roomIsReconnecting(_ room: Room) {
        DispatchQueue.main.async {
            if self.isCurrent() { IosVoiceBridge.shared.emitReconnecting(connection: self.connection) }
        }
    }

    func roomDidReconnect(_ room: Room) {
        DispatchQueue.main.async {
            if self.isCurrent() {
                IosVoiceBridge.shared.emitReconnected(connection: self.connection)
                self.emitRoster(for: room)
            }
        }
    }

    func room(_ room: Room, didDisconnectWithError error: LiveKitError?) {
        let deleted = error?.type == .roomDeleted
        DispatchQueue.main.async {
            if self.isCurrent() {
                IosVoiceBridge.shared.emitDisconnected(connection: self.connection, channelDeleted: deleted)
            }
        }
    }

    func room(_ room: Room, participantDidConnect participant: RemoteParticipant) {
        emitRoster(for: room)
    }

    func room(_ room: Room, participantDidDisconnect participant: RemoteParticipant) {
        emitRoster(for: room)
    }

    func room(_ room: Room, participant: RemoteParticipant, didSubscribeTrack publication: RemoteTrackPublication) {
        emitRoster(for: room)
    }

    func room(_ room: Room, participant: RemoteParticipant, didUnsubscribeTrack publication: RemoteTrackPublication) {
        emitRoster(for: room)
    }

    func room(_ room: Room, didUpdateSpeakingParticipants participants: [Participant]) {
        let seats = participants.compactMap { $0.identity?.stringValue }
        DispatchQueue.main.async {
            if self.isCurrent() { IosVoiceBridge.shared.emitSpeaking(connection: self.connection, seats: seats) }
        }
    }

    func emitRoster(for room: Room) {
        let listeners = room.remoteParticipants.values.compactMap { $0.identity?.stringValue }
        let openMics = room.remoteParticipants.values.compactMap { p -> String? in
            let hasMic = p.audioTracks.contains { !$0.isMuted && $0.isSubscribed }
            return hasMic ? p.identity?.stringValue : nil
        }
        DispatchQueue.main.async {
            if self.isCurrent() {
                IosVoiceBridge.shared.emitRoster(connection: self.connection, listeners: listeners, openMics: openMics)
            }
        }
    }
}

private final class BridgeAudioMeter: NSObject, AudioRenderer, @unchecked Sendable {
    private let report: @Sendable (Double) -> Void
    private var lastReport: CFTimeInterval = 0

    init(report: @escaping @Sendable (Double) -> Void) {
        self.report = report
    }

    func render(pcmBuffer: AVAudioPCMBuffer) {
        let now = CACurrentMediaTime()
        guard now - lastReport >= 0.08 else { return }
        lastReport = now
        guard let channel = pcmBuffer.floatChannelData?[0] else { return }
        let count = Int(pcmBuffer.frameLength)
        guard count > 0 else { return }
        var sum: Float = 0
        for i in 0..<count {
            let s = channel[i]
            sum += s * s
        }
        let rms = sqrt(sum / Float(count))
        report(min(1.0, max(0.0, Double(rms) * 3.5)))
    }
}
#endif
