package com.pocketforge.app.core.common

/** Application-wide result wrapper used by repositories and use-cases. */
sealed interface AppResult<out T> {
    data class Success<T>(val data: T) : AppResult<T>
    data class Failure(val error: AppError) : AppResult<Nothing>

    fun getOrNull(): T? = (this as? Success)?.data

    companion object {
        fun <T> success(data: T): AppResult<T> = Success(data)
        fun failure(error: AppError): AppResult<Nothing> = Failure(error)
    }
}

/**
 * Structured, user-presentable error. No raw exceptions are ever surfaced to UI.
 * Extends Exception so engine code can throw it and callers can map/branch on `kind`.
 */
data class AppError(
    val kind: Kind,
    val messageRes: Int? = null,
    val debugMessage: String? = null,
    val cause: Throwable? = null,
) {
    enum class Kind {
        NETWORK, TIMEOUT, UNAUTHORIZED, INVALID_KEY, RATE_LIMITED, NOT_FOUND,
        MODEL_NOT_FOUND, IO, SECURITY, PERMISSION_DENIED, VALIDATION, UNKNOWN
    }
}


/** Throwable wrapper so engine code may throw a structured [AppError]. */
class AppErrorException(val error: AppError) : Exception(error.debugMessage, error.cause)

/** Maps an exception into a user-facing [AppError]. Never logs secrets. */
fun Throwable.toAppError(): AppError = when (this) {
    is AppErrorException -> error
    is java.io.IOException -> AppError(AppError.Kind.NETWORK, debugMessage = message, cause = this)
    is java.util.concurrent.TimeoutException -> AppError(AppError.Kind.TIMEOUT, debugMessage = message, cause = this)
    is SecurityException -> AppError(AppError.Kind.SECURITY, debugMessage = message, cause = this)
    else -> AppError(AppError.Kind.UNKNOWN, debugMessage = message, cause = this)
}
