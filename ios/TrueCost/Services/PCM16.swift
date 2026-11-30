import AVFoundation

/// Raw mono 16-bit little-endian PCM, as Gemini sends it, converted to the float buffers AVAudioEngine plays.
enum PCM16 {
    /// Gemini speech and Live replies are 24 kHz mono.
    static let playbackRate: Double = 24_000
    /// Longest reply we will play from one stream, to keep memory bounded.
    static let maxFrames = 24_000 * 120

    static func playbackFormat() -> AVAudioFormat {
        AVAudioFormat(standardFormatWithSampleRate: playbackRate, channels: 1)!
    }

    /// Converts whole 16-bit samples. A trailing odd byte is left for the caller to carry into the next chunk.
    static func buffer(from bytes: Data, format: AVAudioFormat) -> AVAudioPCMBuffer? {
        let frames = bytes.count / 2
        guard frames > 0, frames <= maxFrames,
              let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: AVAudioFrameCount(frames)),
              let output = buffer.floatChannelData?[0] else { return nil }
        bytes.withUnsafeBytes { raw in
            for index in 0..<frames {
                let sample = Int16(littleEndian: raw.loadUnaligned(fromByteOffset: index * 2, as: Int16.self))
                output[index] = Float(sample) / 32_768
            }
        }
        buffer.frameLength = AVAudioFrameCount(frames)
        return buffer
    }

    /// A short silent buffer. Playing it last lets the player report when the real audio has finished.
    static func silence(format: AVAudioFormat, frames: AVAudioFrameCount = 2_400) -> AVAudioPCMBuffer? {
        guard let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: frames),
              let output = buffer.floatChannelData?[0] else { return nil }
        output.update(repeating: 0, count: Int(frames))
        buffer.frameLength = frames
        return buffer
    }

    /// Converts microphone audio to 16 kHz mono 16-bit PCM for Live.
    static func inputData(from buffer: AVAudioPCMBuffer, converter: AVAudioConverter, target: AVAudioFormat) -> Data? {
        let ratio = target.sampleRate / buffer.format.sampleRate
        let capacity = AVAudioFrameCount(Double(buffer.frameLength) * ratio) + 16
        guard let output = AVAudioPCMBuffer(pcmFormat: target, frameCapacity: capacity) else { return nil }
        var supplied = false
        var error: NSError?
        let status = converter.convert(to: output, error: &error) { _, inputStatus in
            if supplied {
                inputStatus.pointee = .noDataNow
                return nil
            }
            supplied = true
            inputStatus.pointee = .haveData
            return buffer
        }
        guard status != .error, output.frameLength > 0, let samples = output.int16ChannelData?[0] else { return nil }
        return Data(bytes: samples, count: Int(output.frameLength) * 2)
    }
}

/// Turns microphone buffers of any format into Live's 16 kHz mono PCM. It follows format changes mid-session.
/// Only the audio tap calls it, one buffer at a time.
final class MicEncoder: @unchecked Sendable {
    private let target = AVAudioFormat(commonFormat: .pcmFormatInt16, sampleRate: 16_000, channels: 1, interleaved: true)!
    private var converter: AVAudioConverter?

    func encode(_ buffer: AVAudioPCMBuffer) -> Data? {
        // Voice processing can report several channels with the voice on the first one. Converting all of them
        // down to mono can give silence, so only the first channel is kept.
        guard buffer.frameLength > 0, let source = buffer.floatChannelData?[0],
              let format = AVAudioFormat(standardFormatWithSampleRate: buffer.format.sampleRate, channels: 1),
              let mono = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: buffer.frameLength),
              let output = mono.floatChannelData?[0] else { return nil }
        let stride = buffer.stride
        for index in 0..<Int(buffer.frameLength) {
            output[index] = source[index * stride]
        }
        mono.frameLength = buffer.frameLength
        if converter?.inputFormat != format {
            converter = AVAudioConverter(from: format, to: target)
        }
        guard let converter else { return nil }
        return PCM16.inputData(from: mono, converter: converter, target: target)
    }
}
