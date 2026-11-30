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

    /// The loudest sample in a float buffer, from 0 (silence) to 1. Used to tell a silent microphone from a quiet one.
    static func peak(_ buffer: AVAudioPCMBuffer) -> Float {
        guard let channel = buffer.floatChannelData?[0] else { return 0 }
        var peak: Float = 0
        for index in 0..<Int(buffer.frameLength) {
            peak = max(peak, abs(channel[index]))
        }
        return peak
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
