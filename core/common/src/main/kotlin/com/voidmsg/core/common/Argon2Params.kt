package com.voidmsg.core.common

/**
 * Argon2id KDF cost parameters. Persisted in `device_config.argon2_params` so the
 * cost can be raised in a future migration (architecture 05). Defaults per 07.
 */
data class Argon2Params(
    val memoryKb: Int = 65_536, // 64 MB
    val iterations: Int = 3,
    val parallelism: Int = 2,
    val outputLength: Int = 32,
) {
    /** Serialize as a stable CSV string: "m=65536,t=3,p=2,l=32". */
    fun serialize(): String = "m=$memoryKb,t=$iterations,p=$parallelism,l=$outputLength"

    companion object {
        fun parse(s: String): Argon2Params {
            val map = s.split(",").mapNotNull {
                val kv = it.split("=")
                if (kv.size == 2) kv[0].trim() to kv[1].trim().toInt() else null
            }.toMap()
            return Argon2Params(
                memoryKb = map["m"] ?: 65_536,
                iterations = map["t"] ?: 3,
                parallelism = map["p"] ?: 2,
                outputLength = map["l"] ?: 32,
            )
        }
    }
}
