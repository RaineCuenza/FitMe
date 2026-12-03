package com.fitme.app.data.repository

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.tasks.await
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.util.UUID

/** Exercises the real Firebase SDK against localhost emulators, never production accounts. */
@RunWith(AndroidJUnit4::class)
class FirebaseAccountTest {
    private lateinit var app: FirebaseApp
    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore
    private lateinit var repository: AuthRepository
    private val apiKey = "AIzaSyEmulatorOnlyNotARealApiKey123456789"
    private val email get() = "${app.name}@example.test"
    @Before fun setup() = initialize("test-${UUID.randomUUID()}")
    private fun initialize(name: String) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        app = FirebaseApp.initializeApp(context, FirebaseOptions.Builder().setProjectId("demo-fitme")
            .setApplicationId("1:123456789:android:123456abcdef").setApiKey(apiKey).build(), name)
        auth = FirebaseAuth.getInstance(app).apply { useEmulator("10.0.2.2", 9099) }
        db = FirebaseFirestore.getInstance(app).apply {
            firestoreSettings = FirebaseFirestoreSettings.Builder().setLocalCacheSettings(com.google.firebase.firestore.MemoryCacheSettings.newBuilder().build()).build()
            useEmulator("10.0.2.2", 8085)
        }
        repository = AuthRepository(auth, db, LogoutStore(context, app.name))
    }
    @After fun cleanup() = runBlocking { repository.close(); auth.signOut(); db.terminate().await(); app.delete() }
    @Test fun invalidUnregisteredAndWrongPasswordCannotLogIn() = runBlocking {
        assertTrue(runCatching { repository.login(email, "StrongPassword8") }.isFailure)
        assertNull(auth.currentUser)
        repository.register("Alice", email, "StrongPassword8", "StrongPassword8")
        repository.signOut()
        assertTrue(runCatching { repository.login(email, "WrongPassword8") }.isFailure)
        assertNull(auth.currentUser)
        repository.login(email, "StrongPassword8")
        assertEquals(email, auth.currentUser?.email)
    }
    @Test fun registrationRejectsDuplicatesAndProfileSynchronizes() = runBlocking {
        repository.register("Alice", email, "StrongPassword8", "StrongPassword8")
        withTimeout(15_000) { repository.state.first { it is AuthState.Authenticated && it.user.name == "Alice" } }
        assertTrue(runCatching { repository.register("Duplicate", email, "StrongPassword8", "StrongPassword8") }.isFailure)
        repository.updateName("Lorraine")
        withTimeout(15_000) { repository.state.first { it is AuthState.Authenticated && it.user.name == "Lorraine" } }
        assertEquals("Lorraine", db.collection("users").document(auth.currentUser!!.uid).get().await().getString("displayName"))
        repository.close()
        val restored = AuthRepository(auth, db)
        try {
            val user = withTimeout(15_000) { restored.state.first { it is AuthState.Authenticated && it.user.profileReady } } as AuthState.Authenticated
            assertEquals("Lorraine", user.user.name)
            restored.signOut(); assertNull(auth.currentUser)
        } finally { restored.close() }
    }
    @Test fun resetEmailProducesUsableCodeAndNewPasswordWorks() = runBlocking {
        repository.register("Alice", email, "StrongPassword8", "StrongPassword8")
        repository.resetPassword(email)
        val code = withContext(Dispatchers.IO) {
            val request = Request.Builder().url("http://10.0.2.2:9099/emulator/v1/projects/demo-fitme/oobCodes").build()
            OkHttpClient().newCall(request).execute().use { response ->
                val codes = JSONObject(response.body!!.string()).getJSONArray("oobCodes")
                (0 until codes.length()).map { codes.getJSONObject(it) }.last { it.getString("email") == email && it.getString("requestType") == "PASSWORD_RESET" }.getString("oobCode")
            }
        }
        assertEquals(email, auth.verifyPasswordResetCode(code).await())
        auth.confirmPasswordReset(code, "ChangedPassword9").await()
        repository.signOut()
        assertTrue(runCatching { repository.login(email, "StrongPassword8") }.isFailure)
        repository.login(email, "ChangedPassword9")
        assertEquals(email, auth.currentUser!!.email)
    }
    @Test fun emailVerificationRefreshUpdatesIdentityAndFirestoreAccess() = runBlocking {
        repository.register("Alice", email, "StrongPassword8", "StrongPassword8")
        val user = auth.currentUser!!
        assertFalse(user.isEmailVerified)
        val code = withContext(Dispatchers.IO) {
            OkHttpClient().newCall(Request.Builder().url("http://10.0.2.2:9099/emulator/v1/projects/demo-fitme/oobCodes").build()).execute().use { response ->
                val codes = JSONObject(response.body!!.string()).getJSONArray("oobCodes")
                (0 until codes.length()).map { codes.getJSONObject(it) }.last { it.getString("email") == email && it.getString("requestType") == "VERIFY_EMAIL" }.getString("oobCode")
            }
        }
        auth.applyActionCode(code).await(); repository.refreshUser()
        assertTrue((repository.state.value as AuthState.Authenticated).user.verified)
        val scan = mapOf("schemaVersion" to 1, "createdAt" to com.google.firebase.firestore.FieldValue.serverTimestamp(), "model" to "test", "analysisJson" to "{}")
        db.collection("users").document(user.uid).collection("scans").document("verified-test").set(scan).await()
        Unit
    }
    @Test fun scansFavoritesAndStylePreferencesPersistAndCanBeDeleted() = runBlocking {
        repository.register("Alice", email, "StrongPassword8", "StrongPassword8")
        val verification = withContext(Dispatchers.IO) {
            OkHttpClient().newCall(Request.Builder().url("http://10.0.2.2:9099/emulator/v1/projects/demo-fitme/oobCodes").build()).execute().use { response ->
                val codes = JSONObject(response.body!!.string()).getJSONArray("oobCodes")
                (0 until codes.length()).map { codes.getJSONObject(it) }.last { it.getString("email") == email && it.getString("requestType") == "VERIFY_EMAIL" }.getString("oobCode")
            }
        }
        auth.applyActionCode(verification).await(); repository.refreshUser()
        val cloud = com.fitme.app.data.scanner.StyleCloudRepository(db, repository)
        val analysis = com.fitme.app.domain.scanner.OutfitAnalysis(com.fitme.app.domain.scanner.AnalysisStatus.NO_CLOTHING,
            "No clothing in test fixture", "", emptyList(), emptyList(), emptyList(), emptyList())
        cloud.saveScan(com.fitme.app.domain.scanner.ScanRecord("scan-one", 0, "test-model", analysis))
        cloud.saveScan(com.fitme.app.domain.scanner.ScanRecord("scan-two", 0, "test-model", analysis))
        assertEquals(2, withTimeout(15_000) { cloud.scans().first { it.size == 2 } }.size)
        val saved = com.fitme.app.domain.scanner.SavedProduct("favorite-one", "White shirt search",
            "https://shopee.ph/search?keyword=white+shirt", "SEARCH", "Shopee Philippines", 1)
        cloud.saveFavorite(saved)
        val restored = com.fitme.app.data.scanner.StyleCloudRepository(db, repository)
        val restoredFavorite = withTimeout(15_000) { restored.favorites().first { it.isNotEmpty() && it.first().savedAtMillis > 0 } }.single()
        assertEquals(saved.copy(savedAtMillis = restoredFavorite.savedAtMillis), restoredFavorite)
        val settings = com.fitme.app.data.local.SettingsRepository(ApplicationProvider.getApplicationContext<Context>(), repository, db)
        settings.setStyles(setOf("Formal", "Minimalist"))
        assertEquals("Formal|Minimalist", withTimeout(15_000) { settings.preferences.first { it.styles == "Formal|Minimalist" } }.styles)
        cloud.deleteFavorite(saved.id)
        assertTrue(withTimeout(15_000) { restored.favorites().first { it.isEmpty() } }.isEmpty())
        cloud.deleteScan("scan-one")
        assertEquals("scan-two", withTimeout(15_000) { restored.scans().first { it.size == 1 } }.single().id)
        cloud.deleteAllScans()
        assertTrue(withTimeout(15_000) { restored.scans().first { it.isEmpty() } }.isEmpty())
        val garment = com.fitme.app.domain.scanner.DetectedClothingItem("top", "Shirt", com.fitme.app.domain.scanner.ClothingCategory.TOP,
            "White", "Solid", "Casual", "Loose", "Visible shirt", searchKeywords = listOf("white shirt"))
        val product = com.fitme.app.domain.scanner.SimilarProduct("Fixture shirt", "https://shop.example.com/product/shirt", "Fixture store", price = "₱500", currency = "PHP")
        val snapshot = com.fitme.app.domain.scanner.ItemShoppingSnapshot("top", "white shirt", listOf(product), "Test provider", 1000)
        val outfit = analysis.copy(status = com.fitme.app.domain.scanner.AnalysisStatus.OK, aesthetic = "Casual", items = listOf(garment))
        cloud.saveScan(com.fitme.app.domain.scanner.ScanRecord("shopping-scan", 0, "test-model", outfit, listOf(snapshot)))
        assertEquals(listOf(snapshot), withTimeout(15_000) { restored.scans().first { it.isNotEmpty() } }.single().shopping)
        val productFavorite = com.fitme.app.domain.scanner.SavedProduct("product-one", product.title, product.url, "SIMILAR_PRODUCT", product.source!!, 1, product)
        cloud.saveFavorite(productFavorite)
        assertEquals(product, withTimeout(15_000) { restored.favorites().first { it.isNotEmpty() } }.single().product)
        cloud.deleteFavorite(productFavorite.id); cloud.deleteAllScans()
    }

}
