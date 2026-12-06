package lol.simeon.vox.client

enum class ConnectionState {
    DISCONNECTED,
    /** ServerInfo received, sending Hello and waiting for HelloAck. */
    CONNECTING,
    CONNECTED,
    /** Lost the datagram path; retrying Hello with the existing session. */
    RECONNECTING,
    /** Gave up (UDP blocked, wrong port, ...). */
    FAILED,
}
