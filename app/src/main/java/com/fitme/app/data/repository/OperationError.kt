package com.fitme.app.data.repository

import com.fitme.app.BuildConfig
import com.fitme.app.data.scanner.AiAppCheckException
import com.fitme.app.data.scanner.aiFailureMessage
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.TimeoutCancellationException
import java.io.IOException

class FitMeException(message: String, cause: Throwable? = null) : Exception(message, cause)

fun operationMessage(error: Exception): String = when (error) {
    is TimeoutCancellationException -> "This is taking too long. Check your connection and try again."
    is FitMeException -> error.message.orEmpty()
    is FirebaseNetworkException, is IOException -> "Unable to connect. Check your internet connection and retry."
    is AiAppCheckException, is com.google.firebase.ai.type.FirebaseAIException -> aiFailureMessage(error, BuildConfig.DEBUG)
    is FirebaseTooManyRequestsException -> "Too many requests. Please wait before trying again."
    is FirebaseAuthException -> when (error.errorCode) {
        "ERROR_EMAIL_ALREADY_IN_USE" -> "Unable to register this email. Try signing in or resetting your password."
        "ERROR_WEAK_PASSWORD" -> "Your password does not meet the account password policy."
        "ERROR_INVALID_EMAIL" -> "Enter a valid email address."
        "ERROR_USER_DISABLED" -> "This account is unavailable. Contact your project administrator."
        "ERROR_REQUIRES_RECENT_LOGIN" -> "Please sign in again before changing this account information."
        "ERROR_OPERATION_NOT_ALLOWED" -> "Email/password sign-in has not been enabled for this project."
        else -> "Unable to sign in. Check your email and password and try again."
    }
    is FirebaseFirestoreException -> when (error.code) {
        FirebaseFirestoreException.Code.PERMISSION_DENIED -> "Access denied. Verify your account and the project's access configuration."
        FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED -> "Storage quota reached. Please try again later."
        else -> "Your changes could not be synchronized. Check your connection and retry."
    }
    is IllegalArgumentException -> error.message ?: "Check the information you entered."
    else -> "Something went wrong. Please try again."
}
