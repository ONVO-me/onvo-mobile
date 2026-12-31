import ActivityKit
import SwiftUI
import WidgetKit

/// Dynamic Island and Lock Screen Live Activity for an active ONVO multiplayer room.
@available(iOS 16.2, *)
struct RoomWidget: Widget {
    var body: some WidgetConfiguration {
        ActivityConfiguration(for: IslandRoom.self) { context in
            RoomCard(state: context.state, isStale: context.isStale)
                .activityBackgroundTint(.black.opacity(0.78))
                .activitySystemActionForegroundColor(.white)
                .widgetURL(context.attributes.address)
        } dynamicIsland: { context in
            let state = context.state
            return DynamicIsland {
                DynamicIslandExpandedRegion(.leading) {
                    RoomCover(name: state.cover, side: 54).padding(.leading, 4)
                }
                DynamicIslandExpandedRegion(.center) {
                    RoomTitle(state: state).frame(maxWidth: .infinity, alignment: .leading).padding(.leading, 4)
                }
                DynamicIslandExpandedRegion(.trailing) {
                    RoomFaces(names: state.faces, talker: state.talker, side: 28, most: 3).frame(height: 54).padding(.trailing, 4)
                }
                DynamicIslandExpandedRegion(.bottom) {
                    RoomActions(state: state, isStale: context.isStale).padding(.top, 10)
                }
            } compactLeading: {
                RoomCover(name: state.cover, side: 24)
            } compactTrailing: {
                if let deadline = state.deadline { Countdown(until: deadline).frame(width: 40) } else { RoomSignal(state: state, side: 18) }
            } minimal: {
                if state.mic == .live { RoomSignal(state: state, side: 18) } else { RoomCover(name: state.cover, side: 24) }
            }
            .widgetURL(context.attributes.address)
            .keylineTint(Color.lemon)
        }
    }
}

@available(iOS 16.2, *)
private struct RoomCard: View {
    let state: IslandRoom.ContentState
    let isStale: Bool

    var body: some View {
        ZStack {
            if let art = SharedPictures.image(state.art ?? state.cover) {
                art.resizable()
                    .scaledToFill()
                    .overlay(
                        LinearGradient(
                            colors: [.black.opacity(0.62), .black.opacity(0.84)],
                            startPoint: .top,
                            endPoint: .bottom
                        )
                    )
            }
            VStack(spacing: 14) {
                HStack(spacing: 12) {
                    RoomCover(name: state.cover, side: 54)
                    RoomTitle(state: state)
                    Spacer(minLength: 8)
                    RoomFaces(names: state.faces, talker: state.talker, side: 32, most: 3)
                }
                RoomActions(state: state, isStale: isStale)
            }
            .padding(16)
        }
        .clipped()
        .environment(\.layoutDirection, state.isRTL ? .rightToLeft : .leftToRight)
    }
}

@available(iOS 16.2, *)
private struct RoomTitle: View {
    let state: IslandRoom.ContentState

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(verbatim: state.game).font(.system(size: 17, weight: .semibold)).foregroundStyle(.white)
            HStack(spacing: 4) {
                Text(verbatim: state.room)
                Text(verbatim: "·")
                Text(verbatim: state.seats).monospacedDigit().layoutPriority(1)
            }
            .font(.system(size: 14, weight: .regular))
            .foregroundStyle(.white.opacity(0.66))
        }
        .lineLimit(1)
    }
}

@available(iOS 16.2, *)
private struct RoomActions: View {
    let state: IslandRoom.ContentState
    let isStale: Bool

    var body: some View {
        if let deadline = state.deadline {
            HStack(spacing: 8) {
                Text(verbatim: state.words.back).font(.system(size: 15, weight: .semibold)).foregroundStyle(.white).lineLimit(2)
                Spacer(minLength: 8)
                Countdown(until: deadline).frame(width: 58)
            }
        } else if isStale {
            Text(verbatim: state.words.back)
                .font(.system(size: 15, weight: .semibold))
                .foregroundStyle(.white)
                .frame(maxWidth: .infinity, alignment: .leading)
        } else {
            HStack(spacing: 8) {
                switch state.mic {
                case .live:
                    Button(intent: MuteInRoom()) { label("mic.fill", state.words.mute, .black, Color.lemon) }.buttonStyle(.plain)
                case .off:
                    Button(intent: SpeakInRoom()) { label("mic.slash.fill", state.words.speak, .white, .white.opacity(0.16)) }.buttonStyle(.plain)
                case nil: EmptyView()
                }
                Button(intent: LeaveRoom()) { label("rectangle.portrait.and.arrow.right", state.words.leave, Color.leave, Color.leave.opacity(0.18)) }.buttonStyle(.plain)
            }
        }
    }

    private func label(_ symbol: String, _ text: String, _ ink: Color, _ ground: Color) -> some View {
        HStack(spacing: 6) {
            Image(systemName: symbol).font(.system(size: 15, weight: .semibold))
            Text(verbatim: text).font(.system(size: 15, weight: .semibold)).lineLimit(1).minimumScaleFactor(0.8)
        }
        .foregroundStyle(ink)
        .padding(.horizontal, 10)
        .frame(maxWidth: .infinity)
        .frame(height: 40)
        .background(ground, in: Capsule())
    }
}

@available(iOS 16.2, *)
private struct RoomSignal: View {
    let state: IslandRoom.ContentState
    let side: CGFloat

    var body: some View {
        switch state.mic {
        case .live: Image(systemName: "waveform").font(.system(size: side, weight: .semibold)).foregroundStyle(Color.lemon)
        case .off: Image(systemName: state.isTalking ? "waveform" : "mic.slash").font(.system(size: side, weight: .semibold)).foregroundStyle(.white.opacity(state.isTalking ? 1 : 0.7))
        case nil: Text(verbatim: state.seats).font(.system(size: 13, weight: .semibold)).monospacedDigit().foregroundStyle(.white)
        }
    }
}

private struct Countdown: View {
    let until: Date

    var body: some View {
        Text(timerInterval: Date.now ... max(until, .now), countsDown: true)
            .font(.system(size: 15, weight: .semibold))
            .monospacedDigit()
            .multilineTextAlignment(.trailing)
            .foregroundStyle(Color.hurry)
    }
}

private struct RoomCover: View {
    let name: String?
    let side: CGFloat

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: side * 0.28, style: .continuous)
        Group {
            if let picture = SharedPictures.image(name) {
                picture.resizable().scaledToFill()
            } else {
                Color.white.opacity(0.14).overlay { Image(systemName: "gamecontroller.fill").font(.system(size: side * 0.45)).foregroundStyle(.white) }
            }
        }
        .frame(width: side, height: side)
        .clipShape(shape)
    }
}

private struct RoomFaces: View {
    let names: [String]
    var talker: String? = nil
    let side: CGFloat
    let most: Int

    var body: some View {
        HStack(spacing: -side * 0.3) {
            ForEach(Array(names.prefix(most).enumerated()), id: \.offset) { _, name in
                if let picture = SharedPictures.image(name) {
                    let isTalking = talker != nil && talker == name
                    let shape = RoundedRectangle(cornerRadius: side * (SharedPictures.isSquare(name) ? 0.26 : 0.5), style: .continuous)
                    picture.resizable().scaledToFill()
                        .frame(width: side, height: side)
                        .clipShape(shape)
                        .overlay(shape.strokeBorder(isTalking ? Color.lemon : .black, lineWidth: isTalking ? 2.5 : 2))
                }
            }
        }
    }
}

private extension SharedPictures {
    static func image(_ name: String?) -> Image? {
        name.flatMap { SharedStore.data($0, of: .pictures) }.flatMap { UIImage(data: $0, scale: scale) }.map(Image.init(uiImage:))
    }
}

private extension Color {
    static let lemon = Color(red: 0xC1 / 255, green: 0xFB / 255, blue: 0x55 / 255)
    static let leave = Color(red: 1, green: 0x6B / 255, blue: 0x6A / 255)
    static let hurry = Color(red: 1, green: 0xC2 / 255, blue: 0x5C / 255)
}
