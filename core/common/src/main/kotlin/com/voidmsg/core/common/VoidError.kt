package com.voidmsg.core.common

/**
 * Application-wide error hierarchy. Deliberately does NOT carry sensitive data
 * (no plaintext, keys, PIN) — only a typed cause. Causes are non-null Throwable
 * refs only where they are known to be free of secrets.
 */
sealed class VoidError {

    data class CryptoError(val type: Type, val cause: Throwable? = null) : VoidError() {
        enum class Type { RandomFailure, KdfFailure, EncryptFailure, DecryptFailure, InvalidKey }
    }

    data class KeystoreError(val type: Type, val cause: Throwable? = null) : VoidError() {
        enum class Type { GenerationFailed, AccessFailed, KeyInvalidated, SignFailed }
    }

    data class NetworkError(val type: Type, val cause: Throwable? = null) : VoidError() {
        enum class Type { ConnectFailed, AnnounceFailed, LookupFailed, AckTimeout, HandshakeFailed, Disconnected }
    }

    data class DbError(val type: Type, val cause: Throwable? = null) : VoidError() {
        enum class Type { ReadFailed, WriteFailed, NotFound, MigrationFailed }
    }

    data class TorError(val type: Type, val cause: Throwable? = null) : VoidError() {
        enum class Type { BootstrapFailed, BootstrapTimeout, NotRunning, HiddenServiceFailed }
    }

    data class AuthError(val type: Type) : VoidError() {
        enum class Type { WrongPin, Cooldown, Locked, NotSetUp }
    }

    data class ProtocolError(val type: Type) : VoidError() {
        enum class Type { MalformedPacket, ReplayRejected, AuthFailed, UnknownType, VersionMismatch }
    }

    data class ValidationError(val type: Type) : VoidError() {
        enum class Type { MessageTooLong, EmptyInput, InvalidCode, InvalidOnion }
    }
}
