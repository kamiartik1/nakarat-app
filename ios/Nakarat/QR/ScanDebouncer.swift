import Foundation

final class ScanDebouncer {
    private let windowMs: Int
    private let clock: () -> Int
    private var locked = false
    private var lastValue: String?
    private var lastAt = 0

    init(windowMs: Int = 2_000, clock: @escaping () -> Int = { Int(Date().timeIntervalSince1970 * 1000) }) {
        self.windowMs = windowMs
        self.clock = clock
    }

    func tryAcquire(_ raw: String) -> Bool {
        let value = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !value.isEmpty else { return false }
        let now = clock()
        if lastValue == value && now - lastAt < windowMs {
            return false
        }
        if locked { return false }
        locked = true
        lastValue = value
        lastAt = now
        return true
    }

    func release() {
        locked = false
    }

    func reset() {
        locked = false
        lastValue = nil
        lastAt = 0
    }
}
