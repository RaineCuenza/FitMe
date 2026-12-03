package com.fitme.app.data.repository

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runners.MethodSorters
import java.util.UUID

/** Also run these stages in separate instrumentation invocations to verify actual process restarts. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class SessionRestartTest {
    private lateinit var auth: FirebaseAuth
    private lateinit var repository: AuthRepository
    @Before fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val existing = FirebaseApp.getApps(context).firstOrNull { it.name == "session-restart-test" }
        val app = existing ?: FirebaseApp.initializeApp(context, FirebaseOptions.Builder().setProjectId("demo-fitme")
            .setApplicationId("1:123456789:android:abcdef987654").setApiKey("AIzaSyEmulatorOnlyNotARealApiKey123456789").build(), "session-restart-test")
        auth = FirebaseAuth.getInstance(app)
        val db = FirebaseFirestore.getInstance(app)
        if (existing == null) { auth.useEmulator("10.0.2.2", 9099); db.useEmulator("10.0.2.2", 8085) }
        repository = AuthRepository(auth, db, LogoutStore(context, app.name))
    }
    @After fun cleanup() { repository.close() }
    @Test fun stage1Register() = runBlocking {
        auth.signOut()
        repository.register("Restart test", "${UUID.randomUUID()}@example.test", "StrongPassword8", "StrongPassword8")
        assertNotNull(auth.currentUser)
    }
    @Test fun stage2Restored() = runBlocking {
        assertNotNull("Firebase must restore its session after process death", auth.currentUser)
        val state = withTimeout(15_000) { repository.state.first { it is AuthState.Authenticated && it.user.profileReady } } as AuthState.Authenticated
        assertEquals("Restart test", state.user.name)
    }
    @Test fun stage3Logout() = runBlocking { repository.signOut(); assertNull(auth.currentUser) }
    @Test fun stage4StillSignedOut() = runBlocking {
        assertNull(auth.currentUser)
        withTimeout(15_000) { repository.state.first { it == AuthState.SignedOut } }
        Unit
    }
}
