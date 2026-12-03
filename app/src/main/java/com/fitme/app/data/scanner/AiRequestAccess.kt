package com.fitme.app.data.scanner

import kotlinx.coroutines.CancellationException

internal class AiAppCheckException(cause: Exception) : Exception("App Check verification failed.", cause)

/** Do not upload a photo when the SDK cannot obtain a valid App Check token. */
internal suspend fun <T> withVerifiedAiAccess(
    appCheckToken: suspend () -> String,
    request: suspend () -> T
): T {
    try {
        check(appCheckToken().isNotBlank()) { "App Check returned an empty token." }
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        throw AiAppCheckException(error)
    }
    // Keep request failures separate from attestation failures. The Firebase AI SDK supplies
    // the cached token itself; never copy tokens into prompts, logs or application storage.
    return request()
}
