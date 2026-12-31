#if canImport(ActivityKit) && canImport(AppIntents)
import ActivityKit
import AppIntents
import CryptoKit
import Foundation

/// Live Activity attributes for an active ONVO multiplayer room in Dynamic Island and Lock Screen.
@available(iOS 16.2, *)
struct IslandRoom: ActivityAttributes {
    enum Mic: String, Codable, Hashable { case off, live }

    struct Words: Codable, Hashable {
        var mute: String
        var speak: String
        var leave: String
        var back: String
    }

    struct ContentState: Codable, Hashable {
        var game: String
        var room: String
        var seats: String
        var cover: String?
        var art: String? = nil
        var faces: [String] = []
        var talker: String? = nil
        var mic: Mic?
        var isTalking = false
        var deadline: Date?
        var words: Words
        var isRTL = false
    }

    let game: String
    let room: String

    var address: URL? { URL(string: "onvo://games/\(game)/rooms/\(room)") }
}

enum SharedPictures {
    static let scale: CGFloat = 3

    static func name(_ url: URL) -> String {
        SHA256.hash(data: Data(url.absoluteString.utf8)).prefix(12).map { String(format: "%02x", $0) }.joined() + (url.fragment == "business" ? square : "")
    }

    static func isSquare(_ name: String) -> Bool { name.hasSuffix(square) }
    static func wide(_ url: URL) -> String { name(url) + wideSuffix }
    private static let square = "-square"
    private static let wideSuffix = "-wide"
}

@available(iOS 16.2, *)
@MainActor
enum RoomButtons {
    enum Button { case mute, speak, leave }

    static var press: ((Button) async -> Void)?

    static func pressed(_ button: Button) async {
        if let press { return await press(button) }
        for activity in Activity<IslandRoom>.activities { await activity.end(nil, dismissalPolicy: .immediate) }
    }
}

@available(iOS 16.2, *)
struct MuteInRoom: LiveActivityIntent {
    static let title: LocalizedStringResource = "Mute"
    static let isDiscoverable = false

    func perform() async throws -> some IntentResult {
        await RoomButtons.pressed(.mute)
        return .result()
    }
}

@available(iOS 16.2, *)
struct SpeakInRoom: LiveActivityIntent {
    static let title: LocalizedStringResource = "Speak"
    static let isDiscoverable = false
    static let openAppWhenRun = true

    func perform() async throws -> some IntentResult {
        await RoomButtons.pressed(.speak)
        return .result()
    }
}

@available(iOS 16.2, *)
struct LeaveRoom: LiveActivityIntent {
    static let title: LocalizedStringResource = "Leave"
    static let isDiscoverable = false

    func perform() async throws -> some IntentResult {
        await RoomButtons.pressed(.leave)
        return .result()
    }
}
#endif
