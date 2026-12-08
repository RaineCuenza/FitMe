package com.fitme.app.ui

import android.net.Uri
import android.content.ContextWrapper
import android.content.Intent
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModelProvider
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.fitme.app.UiTestActivity
import com.fitme.app.data.local.*
import com.fitme.app.data.repository.*
import com.fitme.app.domain.scanner.*
import com.fitme.app.ui.scanner.ScannerScreen
import com.fitme.app.ui.scanner.ShopeeSearch
import com.fitme.app.ui.theme.FitMeTheme
import com.fitme.app.ui.viewmodel.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

class ScannerWorkflowTest {
    @get:Rule val compose = createAndroidComposeRule<UiTestActivity>()
    @Test fun reviewCorrectionsRecomputeRealResultsAndSaveActualCatalogOutfit() {
        val app = compose.activity.application
        val database = Room.inMemoryDatabaseBuilder(app,FitMeDatabase::class.java).build()
        val session = object : SessionProvider {
            override val state = MutableStateFlow<AuthState>(AuthState.Authenticated(AuthUser("scanner-test","Test")))
        }
        val repo = OutfitRepository(database,session)
        val builder = OutfitViewModel(app,repo,CatalogRepository(database))
        val vm = ViewModelProvider(compose.activity,ViewModelProvider.AndroidViewModelFactory.getInstance(app))[ScannerViewModel::class.java]
        val input = File.createTempFile("look",".jpg",app.cacheDir)
        var dark by mutableStateOf(false)
        var saved = false
        val opened = mutableListOf<Intent>()
        val shoppingContext = object : ContextWrapper(compose.activity) {
            override fun startActivity(intent: Intent) { opened += intent }
        }
        try {
            runBlocking { database.clothingDao().insertAll(CatalogSeed.items) }
            InstrumentationRegistry.getInstrumentation().context.assets.open("outfits/layers.jpg").use { stream -> input.outputStream().use { stream.copyTo(it) } }
            compose.setContent { CompositionLocalProvider(LocalContext provides shoppingContext) { FitMeTheme(dark) {
                ScannerScreen(vm,CatalogSeed.items,null,"Casual Outing","Casual",{},{},{},builder::addItem,
                    builder::useSuggestion,{ builder.saveSuggestion(it) { saved = true } })
            } } }
            compose.runOnIdle { vm.acceptPhoto(Uri.fromFile(input)) }
            fun scroll(text: String) { compose.onNode(hasScrollAction()).performScrollToNode(hasText(text)) }
            fun click(text: String) { scroll(text); compose.onNodeWithText(text).performClick() }
            compose.waitUntil(15_000) { vm.state.value.step == ScanStep.PREVIEW }
            click("Analyze Outfit")
            compose.waitUntil(45_000) { vm.state.value.step == ScanStep.REVIEW }
            assertTrue(vm.state.value.pieces.any { it.type == GarmentType.JACKET })
            scroll("View recommendations")
            compose.onNodeWithText("View recommendations").assertIsNotEnabled()
            scroll("Confirm or correct")
            compose.onAllNodesWithText("Confirm or correct").onFirst().performClick()
            compose.onNodeWithText("Confirm item").performClick()
            assertTrue(vm.state.value.pieces.any { it.source == PieceSource.CONFIRMED && !it.needsConfirmation })
            // Correct the proposed items before choosing a specific hand-entered shoe.
            compose.runOnIdle { vm.state.value.pieces.toList().forEach { vm.remove(it.id) } }
            click("Add clothing manually")
            compose.onNodeWithText("Tops").performClick()
            compose.onNodeWithText("Footwear").performClick()
            compose.onNodeWithText("Choose type").performClick()
            compose.onNodeWithText("Sneakers").performClick()
            compose.onNodeWithText("Confirm item").performClick()
            assertEquals(GarmentType.SNEAKERS,vm.state.value.pieces.single().type)
            assertNull(vm.state.value.pieces.single().score)
            click("View recommendations")
            compose.waitUntil(10_000) { vm.state.value.step == ScanStep.RESULTS }
            scroll("Outfit assessment")
            compose.onNodeWithText("Outfit assessment").assertIsDisplayed()
            compose.runOnIdle { dark = true }
            scroll("Complete your look")
            val list = compose.onNode(hasScrollAction())
            list.performScrollToNode(hasText("Add to Outfit Builder"))
            compose.onAllNodesWithText("Add to Outfit Builder")[0].performClick()
            val single = builder.builder.value.selections
            assertEquals(1,single.size)
            compose.onAllNodesWithText("Add to Outfit Builder")[0].performClick()
            assertEquals(single,builder.builder.value.selections)
            val chosenItem = CatalogSeed.items.first { it.id == single.values.single() }
            val card = hasTestTag("completion-${chosenItem.id}")
            list.performScrollToNode(card)
            compose.onNode(hasText("Search on Shopee") and hasAnyAncestor(card)).performClick()
            assertEquals(1, opened.size)
            assertEquals(ShopeeSearch.uri(ShopeeSearch.keywords(chosenItem)), opened.single().data)
            assertNotNull(opened.single().`package`)
            click("Add entire outfit to Builder")
            val chosen = builder.builder.value.selections
            assertTrue("Footwear" in chosen && ("Dresses" in chosen || "Bottoms" in chosen && "Tops" in chosen))
            click("Save outfit to Favorites")
            compose.waitUntil(10_000) { saved }
            val stored = runBlocking { repo.outfits.first { it.isNotEmpty() }.single() }
            assertTrue(stored.outfit.isFavorite)
            assertEquals(chosen.values.toSet(),stored.items.map { it.id }.toSet())
            compose.runOnIdle { builder.addItem(CatalogSeed.items.first { it.id == 36L }) }
            assertEquals(36L,builder.builder.value.selections["Footwear"])
            click("Edit detected clothing")
            click("Remove")
            scroll("View recommendations")
            compose.onNodeWithText("View recommendations").assertIsNotEnabled()
        } finally { compose.runOnIdle { vm.newScan() }; input.delete(); database.close() }
    }
}
