package com.voidmsg.core.crypto

/**
 * Canonical HKDF `info` labels (domain separation). Values are fixed by the
 * protocol (architecture 06 §6.3, 05 §field_key, 07 pin-verify) — do NOT change.
 */
object HkdfInfo {
    val HANDSHAKE: ByteArray = "void-handshake-v1".toByteArray(Charsets.US_ASCII)
    val MSG_C2J: ByteArray = "void-msg-creator2joiner-v1".toByteArray(Charsets.US_ASCII)
    val MSG_J2C: ByteArray = "void-msg-joiner2creator-v1".toByteArray(Charsets.US_ASCII)
    val DB_FIELD: ByteArray = "db-field".toByteArray(Charsets.US_ASCII)
    val PIN_VERIFY: ByteArray = "pin-verify".toByteArray(Charsets.US_ASCII)
}
