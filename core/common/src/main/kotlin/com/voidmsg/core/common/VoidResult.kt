package com.voidmsg.core.common

/**
 * Sealed result type used across all layers. Use Cases return [VoidResult] rather
 * than throwing (architecture 02). Unlike [kotlin.Result] this is sealed and
 * carries a typed [VoidError].
 */
sealed class VoidResult<out T> {
    data class Ok<T>(val value: T) : VoidResult<T>()
    data class Err(val error: VoidError) : VoidResult<Nothing>()

    val isOk: Boolean get() = this is Ok
    val isErr: Boolean get() = this is Err

    fun getOrNull(): T? = (this as? Ok)?.value
    fun errorOrNull(): VoidError? = (this as? Err)?.error
}

inline fun <T> VoidResult<T>.onSuccess(block: (T) -> Unit): VoidResult<T> {
    if (this is VoidResult.Ok) block(value)
    return this
}

inline fun <T> VoidResult<T>.onError(block: (VoidError) -> Unit): VoidResult<T> {
    if (this is VoidResult.Err) block(error)
    return this
}

inline fun <T, R> VoidResult<T>.map(transform: (T) -> R): VoidResult<R> = when (this) {
    is VoidResult.Ok -> VoidResult.Ok(transform(value))
    is VoidResult.Err -> this
}

inline fun <T, R> VoidResult<T>.flatMap(transform: (T) -> VoidResult<R>): VoidResult<R> = when (this) {
    is VoidResult.Ok -> transform(value)
    is VoidResult.Err -> this
}

fun <T> VoidResult<T>.getOrElse(fallback: T): T = when (this) {
    is VoidResult.Ok -> value
    is VoidResult.Err -> fallback
}

fun <T> T.asOk(): VoidResult<T> = VoidResult.Ok(this)
fun VoidError.asErr(): VoidResult<Nothing> = VoidResult.Err(this)
