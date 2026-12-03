package com.fitme.app.data.scanner

import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.ai.type.*
import kotlinx.coroutines.TimeoutCancellationException
import java.io.IOException

internal enum class AiFailure {
    APP_CHECK_REJECTED, APP_CHECK_THROTTLED, APP_CHECK_UNAVAILABLE,
    NETWORK, TIMEOUT, QUOTA, CONFIGURATION, MODEL_UNAVAILABLE, PERMISSION_DENIED,
    REGION, PHOTO_BLOCKED, INVALID_RESPONSE, UNKNOWN
}

internal enum class AiRequestPhase { APP_CHECK, PHOTO, GENERATE, RESPONSE }

private fun Throwable.causeChain(): List<Throwable> {
    val chain = mutableListOf<Throwable>()
    var current: Throwable? = this
    while (current != null && current !in chain && chain.size < 8) {
        chain += current
        current = current.cause
    }
    return chain
}

internal fun aiFailure(error: Exception): AiFailure {
    val causes = error.causeChain()
    fun mentions(value: String) = causes.any { it.message.orEmpty().contains(value, ignoreCase = true) }
    return when {
        causes.any { it is TimeoutCancellationException || it is RequestTimeoutException } -> AiFailure.TIMEOUT
        causes.any { it is FirebaseNetworkException || it is IOException } -> AiFailure.NETWORK
        error is AiAppCheckException -> when {
            causes.any { it is FirebaseTooManyRequestsException } || mentions("Too many attempts") -> AiFailure.APP_CHECK_THROTTLED
            mentions("App attestation failed") || mentions("code: 403") -> AiFailure.APP_CHECK_REJECTED
            else -> AiFailure.APP_CHECK_UNAVAILABLE
        }
        error is QuotaExceededException -> AiFailure.QUOTA
        error is APINotConfiguredException || error is ServiceDisabledException || error is InvalidAPIKeyException -> AiFailure.CONFIGURATION
        error is UnsupportedUserLocationException -> AiFailure.REGION
        error is PromptBlockedException || error is ContentBlockedException -> AiFailure.PHOTO_BLOCKED
        error is SerializationException -> AiFailure.INVALID_RESPONSE
        error is ServerException && mentions("model") && (mentions("not found") || mentions("not supported") || mentions("NOT_FOUND")) -> AiFailure.MODEL_UNAVAILABLE
        error is ServerException && (mentions("PERMISSION_DENIED") || mentions("permission denied")) -> AiFailure.PERMISSION_DENIED
        else -> AiFailure.UNKNOWN
    }
}

internal fun aiFailureMessage(error: Exception, debug: Boolean): String = when (aiFailure(error)) {
    AiFailure.APP_CHECK_REJECTED -> if (debug)
        "App Check rejected this development device. Register its debug token for this Android app in Firebase Console, restart FitMe, then retry."
    else "Device verification failed. Reopen FitMe and retry. If it continues, contact support."
    AiFailure.APP_CHECK_THROTTLED -> if (debug)
        "App Check temporarily blocked repeated verification attempts. Confirm the device's debug token is registered in Firebase Console, then wait before retrying."
    else "Device verification is temporarily limited. Please wait before retrying."
    AiFailure.APP_CHECK_UNAVAILABLE -> if (debug)
        "App Check could not verify this development device. Check its debug-token registration and the FitMeAI Logcat diagnostic."
    else "Unable to verify this device. Check your connection and retry."
    AiFailure.NETWORK -> "Unable to connect. Check your internet connection and retry."
    AiFailure.TIMEOUT -> "AI analysis timed out. Check your connection and retry."
    AiFailure.QUOTA -> "AI quota reached. Please try later. Saved scans and marketplace searches remain available."
    AiFailure.CONFIGURATION -> "AI analysis is not configured for this Firebase project. Contact the project administrator."
    AiFailure.MODEL_UNAVAILABLE -> "The configured AI model is unavailable for this project. Contact the project administrator."
    AiFailure.PERMISSION_DENIED -> "The AI service denied access. Contact the project administrator to check Firebase AI Logic access."
    AiFailure.REGION -> "The AI service is unavailable in this region."
    AiFailure.PHOTO_BLOCKED -> "The service could not analyze this photo. Choose a clear photo showing clothing."
    AiFailure.INVALID_RESPONSE -> "The AI response could not be read. Please retry."
    AiFailure.UNKNOWN -> "The AI service could not complete this analysis. Please retry."
}

/** Only fixed labels and exception types: provider messages can contain private request data. */
internal fun aiFailureDiagnostic(error: Exception, phase: AiRequestPhase): String =
    "phase=$phase reason=${aiFailure(error)} causes=${error.causeChain().joinToString(" -> ") { it.javaClass.simpleName }}"
