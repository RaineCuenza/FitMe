package com.fitme.app.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OutfitAccountIsolationTest {
    private lateinit var database: FitMeDatabase

    @Before
    fun createDatabase() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, FitMeDatabase::class.java).build()
    }

    @After
    fun closeDatabase() {
        database.close()
    }

    @Test
    fun outfitsAndPlansAreVisibleOnlyToTheirOwner() = runBlocking {
        val dao = database.outfitDao()
        val accountAOutfit = dao.insertOutfit(
            OutfitEntity(name = "Account A", occasion = "Work", ownerUid = "uid-a")
        )
        val accountBOutfit = dao.insertOutfit(
            OutfitEntity(name = "Account B", occasion = "School", ownerUid = "uid-b")
        )
        dao.insertOutfit(
            OutfitEntity(name = "Legacy", occasion = "Casual", ownerUid = null)
        )
        dao.addPlan(OutfitPlanEntity(outfitId = accountAOutfit, plannedDate = "2026-11-24"))
        val accountBPlan = dao.addPlan(
            OutfitPlanEntity(outfitId = accountBOutfit, plannedDate = "2026-11-25")
        )

        assertEquals(listOf("Account A"), dao.observeAll("uid-a").first().map { it.outfit.name })
        assertEquals(listOf("Account B"), dao.observeAll("uid-b").first().map { it.outfit.name })
        assertEquals(listOf(accountAOutfit), dao.observePlans("uid-a").first().map { it.outfitId })

        assertEquals(0, dao.setFavorite(accountBOutfit, "uid-a", true))
        assertEquals(0, dao.deletePlan(accountBPlan, "uid-a"))
        assertTrue(dao.getById(accountBOutfit, "uid-b")?.outfit?.isFavorite == false)
    }
}
