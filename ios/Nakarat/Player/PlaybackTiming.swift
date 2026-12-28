import Foundation

struct PlaybackTiming: Equatable {
    /// First App Remote probe. A killed Spotify fails this and must be woken.
    var connectProbeSeconds: Double = 1.6
    var connectRetrySeconds: Double = 3.0
    /// How long to keep reconnecting after authorizeAndPlayURI before giving up.
    var wakeReturnSeconds: Double = 20.0
    var confirmSeconds: Double = 2.2
    /// After a play callback error, keep waiting for a playing state before showing failure.
    var failureWindowSeconds: Double = 9.0
    /// How long to keep reading player state after playback starts, until duration arrives.
    var statePollSeconds: Double = 6.0
    var pollNanoseconds: UInt64 = 200_000_000
    /// App Remote play callback timeout. After this, confirm from player state.
    var playCallbackTimeoutSeconds: Double = 4.0
    /// Ignore paused samples only inside this window after play.
    var settleSeconds: Double = 1.5
    /// After a cold-wake connect, wait this long for the first player state before treating the socket as silent.
    var stateReadySeconds: Double = 1.5

    static let production = PlaybackTiming()

    static let testing = PlaybackTiming(
        connectProbeSeconds: 0.8,
        connectRetrySeconds: 0.4,
        wakeReturnSeconds: 2.0,
        confirmSeconds: 0.5,
        failureWindowSeconds: 1.2,
        statePollSeconds: 0.6,
        pollNanoseconds: 20_000_000,
        playCallbackTimeoutSeconds: 0.8,
        settleSeconds: 0.4,
        stateReadySeconds: 0.3
    )
}
