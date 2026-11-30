import AVFoundation
import Testing
@testable import TrueCost

struct MicEncoderTests {
    /// A float buffer with a steady 0.5 signal on the first channel and silence on the others.
    private func buffer(rate: Double, channels: AVAudioChannelCount, frames: AVAudioFrameCount = 4_800) throws -> AVAudioPCMBuffer {
        let layout = try #require(AVAudioChannelLayout(layoutTag: kAudioChannelLayoutTag_DiscreteInOrder | channels))
        let format = AVAudioFormat(standardFormatWithSampleRate: rate, channelLayout: layout)
        let buffer = try #require(AVAudioPCMBuffer(pcmFormat: format, frameCapacity: frames))
        buffer.frameLength = frames
        let data = try #require(buffer.floatChannelData)
        for channel in 0..<Int(channels) {
            data[channel].update(repeating: channel == 0 ? 0.5 : 0, count: Int(frames))
        }
        return buffer
    }

    private func samples(_ data: Data) -> [Int16] {
        data.withUnsafeBytes { Array($0.bindMemory(to: Int16.self)) }
    }

    @Test func monoInputBecomes16kPCM() throws {
        let encoder = MicEncoder()
        let out = samples(try #require(encoder.encode(try buffer(rate: 48_000, channels: 1))))
        // The first chunk is a little short of 1,600 samples while the resampler fills up.
        #expect(out.count > 1_300 && out.count <= 1_616)
        #expect((out.max() ?? 0) > 10_000)
    }

    @Test func manyChannelInputKeepsTheVoiceChannel() throws {
        let encoder = MicEncoder()
        let out = samples(try #require(encoder.encode(try buffer(rate: 48_000, channels: 9))))
        #expect((out.max() ?? 0) > 10_000)
    }

    @Test func followsAFormatChangeMidSession() throws {
        let encoder = MicEncoder()
        _ = encoder.encode(try buffer(rate: 48_000, channels: 1))
        let out = samples(try #require(encoder.encode(try buffer(rate: 24_000, channels: 1, frames: 2_400))))
        #expect(out.count > 1_400 && out.count <= 1_616)
    }

    @Test func emptyBufferGivesNothing() throws {
        let empty = try buffer(rate: 48_000, channels: 1)
        empty.frameLength = 0
        #expect(MicEncoder().encode(empty) == nil)
    }
}
