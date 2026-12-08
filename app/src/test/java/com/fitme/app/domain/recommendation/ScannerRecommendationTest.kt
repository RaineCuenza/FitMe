package com.fitme.app.domain.recommendation

import com.fitme.app.data.local.CatalogSeed
import com.fitme.app.domain.scanner.*
import org.junit.Assert.*
import org.junit.Test

class ScannerRecommendationTest {
    private val catalog = CatalogSeed.items
    private fun piece(type: GarmentType, color: String? = null) = ScanPiece(type.name,type,color)
    @Test fun hotFilipinoWeatherFiltersLayersAndFormalOrRainConflicts() {
        val advice = OutfitRecommender.recommend(catalog,WeatherSituation(33.0,false,"Clear sky"),"Casual Outing","Casual",
            listOf(piece(GarmentType.HOODIE,"Black"),piece(GarmentType.JEANS,"Blue")))
        assertTrue(advice.assessment.contains("may feel warm"))
        val all = advice.recommended + advice.similar + advice.complementary
        assertTrue(all.isNotEmpty() && all.all { it.item in catalog && "Hot" in it.item.weatherConditions && it.reason.isNotBlank() })
        assertFalse(all.any { it.item.category == "Outerwear" })
        val rain = OutfitRecommender.recommend(catalog,WeatherSituation(30.0,true,"Rain"),"Casual Outing","Sporty",emptyList())
        assertFalse((rain.recommended+rain.complementary).any { GarmentType.fromCatalog(it.item)==GarmentType.SANDALS })
    }
    @Test fun missingWeatherUsesRealPreferencesAndCompatibleMissingSlots() {
        val dress = piece(GarmentType.DRESS,"Navy")
        val result = OutfitRecommender.recommend(catalog,null,"Formal Event","Formal",listOf(dress))
        assertTrue(result.assessment.contains("unavailable"))
        assertTrue(result.similar.isNotEmpty() && result.similar.all { it.item.category=="Dresses" && "Formal Event" in it.item.occasions })
        assertTrue(result.outfit!!.items.any { it.category == "Footwear" })
        assertTrue(result.complementary.none { it.item.category in setOf("Tops","Bottoms","Dresses") })
        assertTrue(result.recommended.any { it.item.style=="Formal" })
        assertFalse(result.recommended.map { it.item.category }.groupingBy { it }.eachCount().any { it.value > 1 })
        assertNull(OutfitRecommender.recommend(emptyList(),null,"Formal Event","Formal",listOf(dress)).outfit)
    }
    @Test fun editableWeightsAndConfirmedColorsChangeRankingDeterministically() {
        val red = catalog.first().copy(id=71,name="Red Tee",style="Formal",color="Red")
        val blue = red.copy(id=72,name="Blue Tee",style="Casual",color="Blue")
        val inputs = listOf(red,blue)
        val scan = listOf(piece(GarmentType.TSHIRT,"Red"))
        fun top(weights: RecommendationWeights) = OutfitRecommender.recommend(inputs,null,"Casual Outing","Casual",scan,weights).similar.first().item
        assertEquals(red,top(RecommendationWeights(0.0,0.0,0.0,0.0,1.0)))
        assertEquals(blue,top(RecommendationWeights(0.0,1.0,0.0,0.0,0.0)))
        val uncertain = OutfitRecommender.recommend(inputs,null,"School","Casual",scan.map { it.copy(needsConfirmation=true) })
        assertTrue(uncertain.similar.isEmpty())
    }

    @Test fun complementsReserveTheBaseAsItemsAreSelected() {
        val shoe = listOf(piece(GarmentType.SHOE))
        val base = listOf("Dresses", "Tops", "Bottoms").map { slot -> catalog.first { it.category == slot } }
        fun complements(order: List<Int>): List<String> {
            val options = order.mapIndexed { index, pos -> base[pos].copy(id = index.toLong()) }
            return OutfitRecommender.recommend(options, null, "", "", shoe).complementary.map { it.item.category }
        }
        assertEquals(listOf("Dresses"), complements(listOf(0, 1, 2)))
        assertEquals(listOf("Tops", "Bottoms"), complements(listOf(1, 0, 2)))
        assertEquals(setOf("Bottoms", "Tops"), complements(listOf(2, 0, 1)).toSet())
    }

    @Test fun hotRainExcludesColdRainGearBeforeScoring() {
        val weather = WeatherSituation(33.0, true, "Rain")
        for (occasion in listOf("Work", "Formal Event")) {
            val advice = OutfitRecommender.recommend(catalog, weather, occasion, "Formal",
                listOf(piece(GarmentType.COAT), piece(GarmentType.BOOTS)))
            val shown = advice.recommended + advice.similar + advice.complementary
            assertTrue(advice.assessment.contains("33°C") && advice.assessment.contains("rain", ignoreCase = true))
            assertTrue(shown.isNotEmpty())
            assertTrue(shown.all { "Hot" in it.item.weatherConditions })
            assertFalse(shown.any { it.item.id in setOf(33L, 37L) })
        }
    }

    @Test fun whiteTshirtGetsABottomAndFootwearBeforeAccessoriesInHotWeather() {
        val result = OutfitRecommender.recommend(catalog, WeatherSituation(33.0, false, "Clear sky"),
            "Casual Outing", "Minimalist", listOf(piece(GarmentType.TSHIRT, "White")))
        assertEquals(listOf("Bottoms", "Footwear"), result.complementary.take(2).map { it.item.category })
        assertEquals(listOf(17L, 39L), result.complementary.take(2).map { it.item.id })
        assertTrue(result.complementary.none { it.item.category in setOf("Tops", "Dresses", "Outerwear") })
        assertTrue(result.complementary.all { it.reason.contains("white t-shirt") && it.reason.contains("33°C") })
        assertNull(result.completionNotice)
    }

    @Test fun savedPreferencesChangeAdditionsWithoutWeatherOrReplacementOfReviewedItems() {
        val scan = listOf(piece(GarmentType.TSHIRT, "White"))
        fun advice(style: String) = OutfitRecommender.recommend(catalog, null, "Casual Outing", style, scan)
        val casual = advice("Casual")
        val minimalist = advice("Minimalist")
        assertNotEquals(casual.complementary.first().item.id, minimalist.complementary.first().item.id)
        assertTrue(casual.complementary.take(2).all { it.item.style == "Casual" })
        assertTrue(minimalist.complementary.take(2).all { it.item.style == "Minimalist" })
        assertTrue((casual.complementary + minimalist.complementary).none { it.item.category in setOf("Tops", "Dresses", "Outerwear") })
    }

    @Test fun dressAndShoesAreKeptAndMissingCatalogSlotsProducePartialSuggestions() {
        val reviewed = listOf(piece(GarmentType.DRESS, "Navy"), piece(GarmentType.SNEAKERS, "White"))
        val result = OutfitRecommender.recommend(catalog, null, "Casual Outing", "Casual", reviewed)
        assertTrue(result.complementary.none { it.item.category in setOf("Tops", "Bottoms", "Dresses", "Footwear") })
        val onlyShoes = catalog.filter { it.category == "Footwear" }
        val partial = OutfitRecommender.recommend(onlyShoes, null, "Casual Outing", "Casual",
            listOf(piece(GarmentType.TSHIRT, "White")))
        assertEquals(listOf("Footwear"), partial.complementary.map { it.item.category })
        assertTrue(partial.completionNotice!!.contains("bottoms"))
        assertNull(partial.outfit)
        val empty = OutfitRecommender.recommend(emptyList(), null, "", "", reviewed)
        assertTrue(empty.complementary.isEmpty() && empty.recommended.isEmpty())
    }
}
