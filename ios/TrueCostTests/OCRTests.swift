import Foundation
import Testing
import UIKit
@testable import TrueCost

struct OCRTests {
    private var repo: URL {
        URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()
    }

    @Test func readsTheGymScreenshot() async throws {
        let url = repo.appending(path: "docs/test-images/gym-offer-test.png")
        let image = try #require(UIImage(contentsOfFile: url.path))
        let text = try await TextRecognizer.recognize(image)

        #expect(text.contains("₹999/month"))
        #expect(text.contains("₹2,000"))
        #expect(!text.contains("7999"))
        #expect(text.localizedCaseInsensitiveContains("18%"))
        #expect(Finance.normalise(text).contains("minimum commitment of 12 months"))
    }

    @Test func ocrTextFeedsTheSameChecks() async throws {
        let url = repo.appending(path: "docs/test-images/gym-offer-test.png")
        let loaded = try await DocumentLoader.load(url)
        #expect(loaded.pages.count == 1)
        #expect(loaded.wordCount > 20)
    }

    @Test func rupeeRepairNeedsBothPassesToDisagree() {
        let box = CGRect(x: 0.1, y: 0.8, width: 0.5, height: 0.05)
        let accurate = [TextRecognizer.Line(box: box, text: "7999/month. Fee 72,000 and 7500")]
        let fast = [TextRecognizer.Line(box: box, text: "t999/month. Fee t2,000 and 7500")]
        let text = TextRecognizer.layout(accurate, repairing: fast)
        #expect(text == "₹999/month. Fee ₹2,000 and 7500")
    }

    @Test func realSevensAreLeftAlone() {
        let box = CGRect(x: 0.1, y: 0.5, width: 0.5, height: 0.05)
        let both = [TextRecognizer.Line(box: box, text: "Room 7999 costs 700")]
        #expect(TextRecognizer.layout(both, repairing: both) == "Room 7999 costs 700")
    }
}
