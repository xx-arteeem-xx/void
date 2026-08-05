package com.voidmsg.core.domain.usecase

import com.voidmsg.core.common.VoidConstants
import com.voidmsg.core.common.VoidError
import com.voidmsg.core.common.VoidResult
import com.voidmsg.core.domain.model.DecryptedText
import com.voidmsg.core.domain.model.EncryptedMessageModel
import com.voidmsg.core.domain.repository.MessageRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/**
 * Send a message. Validates length (≤ 4000), then encrypts + persists as PENDING
 * and attempts delivery. No connection → stays PENDING (not an error). Encryption
 * runs on Default, disk/socket on IO — inside the repository (02, 04).
 */
class SendMessageUseCase @Inject constructor(
    private val messages: MessageRepository,
) {
    suspend operator fun invoke(chatId: ByteArray, plaintext: CharArray): VoidResult<ByteArray> {
        if (plaintext.isEmpty()) {
            return VoidResult.Err(VoidError.ValidationError(VoidError.ValidationError.Type.EmptyInput))
        }
        if (plaintext.size > VoidConstants.MAX_MESSAGE_LEN) {
            return VoidResult.Err(VoidError.ValidationError(VoidError.ValidationError.Type.MessageTooLong))
        }
        return messages.sendMessage(chatId, plaintext)
    }
}

/** Messages as an encrypted-hex stream; decryption is on request (02, 03 §3.6). */
class GetMessagesUseCase @Inject constructor(
    private val messages: MessageRepository,
) {
    operator fun invoke(chatId: ByteArray): Flow<List<EncryptedMessageModel>> =
        messages.getMessagesFlow(chatId)
}

/**
 * Decrypt one message on demand. Returns a [DecryptedText] (CharArray) the caller
 * must close. The 30s re-encrypt timer is owned by the ViewModel, NOT here
 * (architecture 02, 03 §3.6). Decryption runs on Default in the repository.
 */
class DecryptMessageUseCase @Inject constructor(
    private val messages: MessageRepository,
) {
    suspend operator fun invoke(messageId: ByteArray): VoidResult<DecryptedText> =
        messages.decryptMessage(messageId)
}
