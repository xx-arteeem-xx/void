package com.voidmsg.feature.chat

/** Chat-flow routes (architecture 08). chatId + ephemeral code are route args. */
object ChatRoutes {
    const val CREATE_CHAT = "create_chat"
    const val JOIN_CHAT = "join_chat"
    const val CODE_DISPLAY = "code_display/{chatId}/{code}"
    const val CHAT = "chat/{chatId}"
    const val CHAT_SETTINGS = "chat_settings/{chatId}"

    fun codeDisplay(chatIdHex: String, code: String) = "code_display/$chatIdHex/$code"
    fun chat(chatIdHex: String) = "chat/$chatIdHex"
    fun chatSettings(chatIdHex: String) = "chat_settings/$chatIdHex"
}

internal fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

internal fun String.hexToBytes(): ByteArray {
    val clean = if (length % 2 == 0) this else "0$this"
    return ByteArray(clean.length / 2) { clean.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}
