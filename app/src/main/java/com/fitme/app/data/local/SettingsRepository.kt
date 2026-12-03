package com.fitme.app.data.local

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.fitme.app.data.repository.SessionProvider
import com.fitme.app.data.repository.AuthState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.SetOptions

private val Context.fitMeDataStore by preferencesDataStore(name = "fitme_settings")

data class UserPreferences(
    val darkMode: Boolean = false,
    val city: String = "Calapan City, Philippines",
    val latitude: Double = 13.41,
    val longitude: Double = 121.18,
    val style: String = "Minimalist",
    val occasion: String = "Casual Outing",
    val styles: String = "Minimalist|Smart Casual",
    val onboardingCompleted: Boolean = false,
    val ownerUid: String? = null,
    val isLoaded: Boolean = false
)

/** Device preferences use UID-specific keys; style preferences also synchronize through Firestore. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class SettingsRepository(
    private val context: Context,
    private val authRepository: SessionProvider,
    private val cloud: com.google.firebase.firestore.FirebaseFirestore? = null
) {
    val syncError = MutableStateFlow<String?>(null)
    val preferences: Flow<UserPreferences> = authRepository.state
        .map { (it as? AuthState.Authenticated)?.user?.uid }
        .distinctUntilChanged()
        .flatMapLatest { uid ->
            if (uid == null) {
                flowOf(UserPreferences())
            } else {
                combine(context.fitMeDataStore.data.catch { error ->
                    if (error is java.io.IOException) { syncError.value = "Device preferences could not be loaded."; emit(androidx.datastore.preferences.core.emptyPreferences()) } else throw error
                }, cloudStyles(uid)) { settings, remoteStyles ->
                    UserPreferences(
                        darkMode = settings[booleanPreferencesKey(key(uid, "dark_mode"))] ?: false,
                        city = settings[stringPreferencesKey(key(uid, "city"))] ?: "Calapan City, Philippines",
                        latitude = settings[doublePreferencesKey(key(uid, "latitude"))] ?: 13.41,
                        longitude = settings[doublePreferencesKey(key(uid, "longitude"))] ?: 121.18,
                        style = remoteStyles?.firstOrNull() ?: settings[stringPreferencesKey(key(uid, "style"))] ?: "Minimalist",
                        occasion = settings[stringPreferencesKey(key(uid, "occasion"))] ?: "Casual Outing",
                        styles = remoteStyles?.joinToString("|") ?: settings[stringPreferencesKey(key(uid, "styles"))] ?: "Minimalist|Smart Casual",
                        onboardingCompleted = settings[booleanPreferencesKey(key(uid, "onboarding_complete"))] ?: false,
                        ownerUid = uid,
                        isLoaded = true
                    )
                }
            }
        }

    val isDarkMode: Flow<Boolean> = preferences.map { it.darkMode }.distinctUntilChanged()

    suspend fun setDarkMode(enabled: Boolean) = editForCurrentUser { uid, settings ->
        settings[booleanPreferencesKey(key(uid, "dark_mode"))] = enabled
    }

    suspend fun setStyle(style: String) = setStyles(setOf(style))

    suspend fun setStyles(styles: Set<String>) {
        require(styles.isNotEmpty() && styles.size <= 8) { "Select at least one style." }
        val uid = authRepository.currentUserId() ?: error("Sign in again.")
        cloud?.let { db -> withTimeout(20_000) {
            db.collection("users").document(uid).set(mapOf("stylePreferences" to styles.toList(),
                "updatedAt" to FieldValue.serverTimestamp()), SetOptions.merge()).await()
        } }
        if (authRepository.currentUserId() != uid) return
        editForCurrentUser { owner, settings ->
            settings[stringPreferencesKey(key(owner, "styles"))] = styles.joinToString("|")
            settings[stringPreferencesKey(key(owner, "style"))] = styles.first()
        }
    }

    private fun cloudStyles(uid: String): Flow<List<String>?> = if (cloud == null) flowOf(null) else callbackFlow {
        trySend(null)
        val listener = cloud.collection("users").document(uid).addSnapshotListener { snapshot, error ->
            if (error != null) syncError.value = "Style preferences could not synchronize. Check your connection and account setup."
            else {
                syncError.value = null
                val styles = (snapshot?.get("stylePreferences") as? List<*>)?.filterIsInstance<String>()?.takeIf { it.isNotEmpty() }
                trySend(styles)
            }
        }
        awaitClose { listener.remove() }
    }

    suspend fun completeOnboarding() = editForCurrentUser { uid, settings ->
        settings[booleanPreferencesKey(key(uid, "onboarding_complete"))] = true
    }

    suspend fun setOccasion(occasion: String) = editForCurrentUser { uid, settings ->
        settings[stringPreferencesKey(key(uid, "occasion"))] = occasion
    }

    suspend fun setCity(name: String, latitude: Double, longitude: Double) =
        editForCurrentUser { uid, settings ->
            settings[stringPreferencesKey(key(uid, "city"))] = name
            settings[doublePreferencesKey(key(uid, "latitude"))] = latitude
            settings[doublePreferencesKey(key(uid, "longitude"))] = longitude
        }

    private suspend inline fun editForCurrentUser(
        crossinline update: (String, MutablePreferences) -> Unit
    ) {
        val uid = authRepository.currentUserId() ?: error("Sign in before changing personal settings.")
        context.fitMeDataStore.edit { settings -> update(uid, settings) }
    }

    private fun key(uid: String, name: String) = "user_${uid}_$name"
}
