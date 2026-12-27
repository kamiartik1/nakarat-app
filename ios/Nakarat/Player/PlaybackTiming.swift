import Foundation

struct PlaybackTiming: Equatable {
    /// First App Remote probe. A killed Spotify fails this and must be woken.
    var connectProbeSeconds: Double = 1.6
    var connectRetrySeconds: Double = 3.0
    /// How long to keep reconnecting after authorizeAndPlayURI before giving up.
    var wakeReturnSeconds: Double = 20.0
    var confirmSeconds: Double = 2.2
    var pollNanoseconds: UInt64 = 200_000_000

    static let production = PlaybackTiming()

    static let testing = PlaybackTiming(
        connectProbeSeconds: 0.8,
        connectRetrySeconds: 0.4,
        wakeReturnSeconds: 2.0,
        confirmSeconds: 0.5,
        pollNanoseconds: 20_000_000
    )
}
