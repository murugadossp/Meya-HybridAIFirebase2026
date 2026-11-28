import AVFoundation
import SwiftUI

private struct SpeechPlaybackLifecycle: ViewModifier {
    @Environment(\.scenePhase) private var scenePhase
    var playback: ReadAloudPlayback

    func body(content: Content) -> some View {
        content
            .onChange(of: scenePhase) { _, phase in
                if phase == .background { playback.stop() }
            }
            .onReceive(NotificationCenter.default.publisher(for: AVAudioSession.interruptionNotification)
                .receive(on: RunLoop.main)) { notification in
                    if notification.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt == AVAudioSession.InterruptionType.began.rawValue {
                        playback.stop()
                    }
                }
            .onReceive(NotificationCenter.default.publisher(for: AVAudioSession.routeChangeNotification)
                .receive(on: RunLoop.main)) { notification in
                    if notification.userInfo?[AVAudioSessionRouteChangeReasonKey] as? UInt == AVAudioSession.RouteChangeReason.oldDeviceUnavailable.rawValue {
                        playback.stop()
                    }
                }
            .onDisappear { playback.stop() }
    }
}

extension View {
    func stopSpeechWhenLeaving(_ playback: ReadAloudPlayback) -> some View {
        modifier(SpeechPlaybackLifecycle(playback: playback))
    }
}
