package com.fitme.app.data.repository

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Only a logout flag, never credentials. Commit off the UI thread before reporting logout complete. */
class LogoutStore(context: Context, scope: String) {
    private val preferences = context.applicationContext.getSharedPreferences("fitme_logout_${scope.hashCode()}", Context.MODE_PRIVATE)
    @Volatile var signedOut: Boolean = preferences.getBoolean("signed_out", false)
        private set
    suspend fun setSignedOut(value: Boolean) = withContext(Dispatchers.IO) {
        check(preferences.edit().putBoolean("signed_out", value).commit()) { "Your device could not save the account session state. Please retry." }
        signedOut = value
    }
}
