package com.fitme.app.data.repository

import com.fitme.app.domain.auth.AccountValidation
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

/** Identity comes exclusively from Firebase Authentication. Never store credentials ourselves. */
data class AuthUser(
    val uid: String,
    val name: String,
    val email: String = "",
    val verified: Boolean = false,
    val profileReady: Boolean = false,
    val profileError: String? = null,
    val profileLoaded: Boolean = false
)
sealed interface AuthState {
    data object Initializing : AuthState
    data object SetupRequired : AuthState
    data object SignedOut : AuthState
    data class Authenticated(val user: AuthUser) : AuthState
}
interface SessionProvider {
    val state: StateFlow<AuthState>
    fun currentUserId(): String? = (state.value as? AuthState.Authenticated)?.user?.uid
}

class AuthRepository(private val auth: FirebaseAuth?, private val db: FirebaseFirestore?, private val logoutStore: LogoutStore? = null) : SessionProvider {
    private val mutableState = MutableStateFlow<AuthState>(AuthState.Initializing)
    override val state: StateFlow<AuthState> = mutableState.asStateFlow()
    private var profileListener: ListenerRegistration? = null
    private val authListener = FirebaseAuth.AuthStateListener { observe(it.currentUser) }

    init {
        if (auth == null || db == null) mutableState.value = AuthState.SetupRequired
        else {
            if (logoutStore?.signedOut == true) auth.signOut()
            auth.addAuthStateListener(authListener)
        }
    }

    private fun observe(user: FirebaseUser?) {
        profileListener?.remove()
        profileListener = null
        if (user == null || logoutStore?.signedOut == true) { mutableState.value = AuthState.SignedOut; return }
        val old = (state.value as? AuthState.Authenticated)?.user?.takeIf { it.uid == user.uid }
        mutableState.value = AuthState.Authenticated(
            AuthUser(user.uid, old?.name.orEmpty(), user.email.orEmpty(), user.isEmailVerified,
                old?.profileReady ?: false)
        )
        profileListener = db!!.collection("users").document(user.uid).addSnapshotListener { snapshot, error ->
            if (auth?.currentUser?.uid != user.uid) return@addSnapshotListener
            val name = snapshot?.getString("displayName").orEmpty()
            mutableState.value = AuthState.Authenticated(AuthUser(
                user.uid, name, auth.currentUser?.email.orEmpty(), auth.currentUser?.isEmailVerified == true,
                snapshot?.exists() == true && name.isNotBlank(),
                error?.let { operationMessage(it) }, profileLoaded = snapshot != null
            ))
        }
    }

    suspend fun login(email: String, password: String) = withTimeout(30_000) {
        require(password.isNotEmpty()) { "Enter your password." }
        requireAuth().signInWithEmailAndPassword(AccountValidation.email(email), password).await()
        logoutStore?.setSignedOut(false)
        observe(requireAuth().currentUser)
    }

    suspend fun register(name: String, email: String, password: String, confirmation: String) = withTimeout(30_000) {
        val validName = AccountValidation.name(name)
        val validEmail = AccountValidation.email(email)
        AccountValidation.password(password, confirmation)
        val user = requireAuth().createUserWithEmailAndPassword(validEmail, password).await().user
            ?: throw FitMeException("Account creation did not complete. Try signing in.")
        logoutStore?.setSignedOut(false)
        observe(user)
        // Auth and Firestore cannot share a transaction. The UI offers profile repair if this fails.
        db!!.collection("users").document(user.uid).set(mapOf(
            "displayName" to validName, "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(), "schemaVersion" to 1
        )).await()
        user.sendEmailVerification().await()
        observe(user)
    }

    suspend fun resetPassword(email: String) = withTimeout(30_000) {
        try { requireAuth().sendPasswordResetEmail(AccountValidation.email(email)).await() }
        catch (e: FirebaseAuthException) { if (e.errorCode != "ERROR_USER_NOT_FOUND") throw e }
    }
    suspend fun resendVerification() = withTimeout(30_000) {
        (requireAuth().currentUser ?: throw FitMeException("Sign in again.")).sendEmailVerification().await()
    }
    suspend fun refreshUser() = withTimeout(30_000) {
        val user = requireAuth().currentUser ?: return@withTimeout
        try { user.reload().await(); user.getIdToken(true).await(); observe(requireAuth().currentUser) }
        catch (e: FirebaseAuthException) { signOut(); throw e }
    }
    suspend fun updateName(name: String) = withTimeout(30_000) {
        val uid = requireAuth().currentUser?.uid ?: throw FitMeException("Sign in again.")
        db!!.collection("users").document(uid).set(mapOf(
            "displayName" to AccountValidation.name(name), "updatedAt" to FieldValue.serverTimestamp(), "schemaVersion" to 1
        ), SetOptions.merge()).await()
    }
    suspend fun signOut() {
        profileListener?.remove(); profileListener = null
        try { logoutStore?.setSignedOut(true) }
        finally {
            auth?.signOut()
            mutableState.value = if (auth == null) AuthState.SetupRequired else AuthState.SignedOut
        }
    }
    fun close() { profileListener?.remove(); auth?.removeAuthStateListener(authListener) }
    private fun requireAuth() = auth ?: throw FitMeException("Firebase is not configured. See the project setup instructions.")
}
