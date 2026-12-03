package com.fitme.app.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fitme.app.data.local.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Test-only identities exercise local account isolation; production has no demo login. */
@RunWith(AndroidJUnit4::class)
class DemoSessionTest {
    private class TestSession : SessionProvider {
        override val state = MutableStateFlow<AuthState>(AuthState.SignedOut)
        fun login(uid: String) { state.value = AuthState.Authenticated(AuthUser(uid, "Test account")) }
        fun logout() { state.value = AuthState.SignedOut }
    }
    @Test fun missingFirebaseConfigurationNeverAuthenticates() = runBlocking {
        val repository = AuthRepository(null, null)
        assertEquals(AuthState.SetupRequired, repository.state.value)
        assertNull(repository.currentUserId())
        assertTrue(runCatching { repository.login("madeup@example.com", "FakePassword8") }.isFailure)
        assertNull(repository.currentUserId())
    }
    @Test fun privateOutfitsFavoritesAndPlansRemainIsolatedAcrossSessions() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context, FitMeDatabase::class.java).build()
        val session = TestSession()
        try {
            val dao = database.outfitDao()
            database.clothingDao().insertAll(CatalogSeed.items.take(1))
            val other = dao.insertOutfit(OutfitEntity(name = "Other", occasion = "Work", ownerUid = "bob"))
            dao.insertOutfit(OutfitEntity(name = "Legacy", occasion = "Casual"))
            val repository = OutfitRepository(database, session)
            assertTrue(repository.outfits.first().isEmpty())
            session.login("alice")
            assertNull(repository.find(other))
            assertTrue(runCatching { repository.setFavorite(other, true) }.isFailure)
            assertTrue(runCatching { repository.delete(other) }.isFailure)
            val id = repository.save(null, "Alice look", "Casual Outing", listOf(1L), favorite = true)
            repository.plan(id, "2026-12-01")
            session.logout()
            assertTrue(repository.outfits.first().isEmpty()); assertTrue(repository.plans.first().isEmpty())
            session.login("bob")
            assertNull(repository.find(id)); assertTrue(repository.plans.first().isEmpty())
            session.login("alice")
            assertEquals(id, repository.outfits.first().single().outfit.id)
            assertTrue(repository.outfits.first().single().outfit.isFavorite)
            assertEquals(id, repository.plans.first().single().outfitId)
            repository.save(id, "Edited", "Work", listOf(1L), favorite = false)
            assertFalse(repository.find(id)!!.outfit.isFavorite)
        } finally { database.close() }
    }
}
