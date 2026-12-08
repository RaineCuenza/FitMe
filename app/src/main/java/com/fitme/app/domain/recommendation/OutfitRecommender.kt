package com.fitme.app.domain.recommendation

import com.fitme.app.data.local.ClothingItemEntity
import com.fitme.app.data.remote.WeatherResponse
import com.fitme.app.domain.scanner.*
import kotlin.math.roundToInt

data class OutfitSuggestion(val items: List<ClothingItemEntity>, val reason: String, val occasion: String)

data class WeatherSituation(val temperature: Double, val rainExpected: Boolean, val label: String) {
    val band: String get() = when {
        temperature >= 30 -> "Hot"
        temperature >= 24 -> "Warm"
        temperature >= 18 -> "Cool"
        else -> "Cold"
    }
}

data class RecommendationWeights(val weather: Double = .35, val style: Double = .25, val occasion: Double = .20,
    val compatibility: Double = .15, val color: Double = .05) {
    init { require(listOf(weather, style, occasion, compatibility, color).all { it.isFinite() && it >= 0 }) }
}

data class RankedGarment(val item: ClothingItemEntity, val score: Double, val reason: String)
data class OutfitAdvice(val assessment: String, val outfit: OutfitSuggestion?, val recommended: List<RankedGarment>,
    val similar: List<RankedGarment>, val complementary: List<RankedGarment>, val completionNotice: String? = null)

object OutfitRecommender {
    fun describe(weather: WeatherResponse): WeatherSituation? {
        val current = weather.current ?: return null
        if (!current.temperature.isFinite()) return null
        val rainProbability = weather.daily?.rainProbability?.firstOrNull() ?: 0
        val rainyCodes = setOf(51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82, 95, 96, 99)
        val rainy = current.precipitation > 0.1 || current.weatherCode in rainyCodes || rainProbability >= 55
        val label = when {
            current.weatherCode in rainyCodes -> "Rain or showers"
            current.weatherCode == 0 -> "Clear sky"
            current.weatherCode in 1..3 -> "Partly cloudy"
            current.weatherCode in 45..48 -> "Foggy"
            current.weatherCode in 71..77 -> "Snow"
            else -> "Variable conditions"
        }
        return WeatherSituation(current.temperature, rainy, label)
    }

    fun suggest(catalog: List<ClothingItemEntity>, situation: WeatherSituation?, occasion: String, style: String,
                limit: Int = 3): List<OutfitSuggestion> {
        val ranked = rank(catalog, situation, occasion, style, emptyList(), RecommendationWeights())
        return outfits(ranked, situation, occasion, limit)
    }

    fun recommend(catalog: List<ClothingItemEntity>, weather: WeatherSituation?, occasion: String,
                  styles: String, pieces: List<ScanPiece>, weights: RecommendationWeights = RecommendationWeights()): OutfitAdvice {
        val reviewed = pieces.filterNot { it.needsConfirmation }
        val ranked = rank(catalog, weather, occasion, styles, reviewed, weights)
        val outfit = outfits(ranked, weather, occasion, 1).firstOrNull()
        val byId = ranked.associateBy { it.item.id }
        val recommended = outfit?.items.orEmpty().mapNotNull { byId[it.id] }
        val types = reviewed.map { it.type }
        val similar = ranked.filter { entry ->
            val match = GarmentType.fromCatalog(entry.item)
            types.any { it.slot == match.slot && it.family == match.family }
        }.take(4).map { it.copy(reason = "Resembles your reviewed ${GarmentType.fromCatalog(it.item).slot.lowercase()}. ${it.reason}") }
        val completion = complete(ranked, weather, reviewed)
        return OutfitAdvice(assess(catalog, weather, occasion, styles, reviewed), outfit, recommended, similar,
            completion.first, completion.second)
    }

    /** Keep the reviewed garments; fill essential slots before considering optional additions. */
    private fun complete(ranked: List<RankedGarment>, weather: WeatherSituation?, pieces: List<ScanPiece>)
        : Pair<List<RankedGarment>, String?> {
        if (pieces.isEmpty()) return emptyList<RankedGarment>() to "Review at least one clothing item first."
        val occupied = pieces.map { it.type.slot }.toSet()
        val best = ranked.groupBy { it.item.category }.mapValues { it.value.first() }
        val selected = mutableListOf<RankedGarment>()
        val missing = mutableListOf<String>()
        fun fill(slot: String) {
            if (slot in occupied) return
            val item = best[slot]
            if (item != null) selected += item else missing += slot.lowercase()
        }
        when {
            "Dresses" in occupied -> Unit
            "Tops" in occupied || "Bottoms" in occupied -> { fill("Tops"); fill("Bottoms") }
            else -> {
                val bases = buildList {
                    best["Dresses"]?.let { add(listOf(it)) }
                    val top = best["Tops"]
                    val bottom = best["Bottoms"]
                    if (top != null && bottom != null) add(listOf(top, bottom))
                }
                val base = bases.sortedWith(compareByDescending<List<RankedGarment>> { entries ->
                    entries.map { it.score }.average()
                }.thenBy { entries -> entries.minOf { it.item.id } }).firstOrNull()
                if (base != null) selected += base else { fill("Tops"); fill("Bottoms") }
            }
        }
        fill("Footwear")
        fun optional(slot: String) {
            if (selected.size < 3 && slot !in occupied) best[slot]?.let { selected += it }
        }
        if (weather != null && layerUseful(weather)) optional("Outerwear")
        optional("Accessories")
        val anchor = pieces.take(2).joinToString(" and ") { it.name.lowercase() }
        val additions = selected.map { it.copy(reason = "Adds ${it.item.category.lowercase()} alongside your $anchor. ${it.reason}") }
        val notice = missing.takeIf { it.isNotEmpty() }?.let {
            "No suitable ${it.joinToString(" or ")} are available in the catalog for this occasion and weather. Use the available suggestions or adjust your occasion."
        }
        return additions to notice
    }

    private fun rank(catalog: List<ClothingItemEntity>, weather: WeatherSituation?, occasion: String, styles: String,
                     pieces: List<ScanPiece>, weights: RecommendationWeights): List<RankedGarment> {
        val preferences = styles.split('|').filter(String::isNotBlank)
        val colors = pieces.mapNotNull { it.color }
        return catalog.distinctBy { it.id }.mapNotNull { item ->
            if (occasion.isNotBlank() && item.occasions.isNotEmpty() && occasion !in item.occasions) return@mapNotNull null
            val protective = weather?.rainExpected == true && "Rainy" in item.weatherConditions
            if (weather != null && item.weatherConditions.isNotEmpty()) {
                if (weather.band !in item.weatherConditions && (weather.band == "Hot" || !protective)) return@mapNotNull null
                if (weather.rainExpected && GarmentType.fromCatalog(item) == GarmentType.SANDALS) return@mapNotNull null
            }
            if (item.category == "Outerwear" && !layerUseful(weather)) return@mapNotNull null
            val reasons = mutableListOf<String>()
            var sum = 0.0
            var total = 0.0
            fun factor(weight: Double, value: Double) { sum += weight * value; total += weight }
            if (weather != null && item.weatherConditions.isNotEmpty()) {
                val weatherScore = if (weather.rainExpected && item.category in setOf("Footwear","Outerwear") && !protective) .35 else 1.0
                factor(weights.weather, weatherScore)
                if (protective) reasons += "suited to rain" else if (weather.band in item.weatherConditions) reasons += "suited to ${weather.temperature.roundToInt()}°C"
            }
            if (preferences.isNotEmpty() && item.style.isNotBlank()) {
                val match = item.style in preferences
                factor(weights.style, if (match) 1.0 else 0.0)
                if (match) reasons += "matches your ${item.style.lowercase()} preference"
            }
            if (occasion.isNotBlank() && item.occasions.isNotEmpty()) {
                factor(weights.occasion, 1.0)
                reasons += "fits ${occasion.lowercase()}"
            }
            if (pieces.isNotEmpty()) {
                factor(weights.compatibility, resemblance(item,pieces))
                if (reasons.isEmpty()) reasons += "pairs with the reviewed pieces"
            }
            if (colors.isNotEmpty() && item.color.isNotBlank()) {
                val matches = colors.count { GarmentColors.coordinates(item.color,it) }
                factor(weights.color, matches.toDouble()/colors.size)
                if (matches > 0) reasons += "coordinates with ${colors.first { GarmentColors.coordinates(item.color,it) }.lowercase()}"
            }
            val reason = reasons.joinToString(", ").replaceFirstChar { it.uppercase() }.ifBlank { "Available in your FITME catalog" } + "."
            RankedGarment(item, if (total > 0) sum / total else 0.0, reason)
        }.sortedWith(compareByDescending<RankedGarment> { it.score }.thenBy { it.item.id })
    }

    private fun resemblance(item: ClothingItemEntity, pieces: List<ScanPiece>): Double {
        val type = GarmentType.fromCatalog(item)
        return pieces.maxOfOrNull {
            when {
                type == it.type -> 1.0
                type.slot == it.type.slot && type.family == it.type.family -> .93
                type.slot == it.type.slot -> .48
                (type.slot == "Dresses" && it.type.slot in setOf("Tops","Bottoms")) ||
                    (it.type.slot == "Dresses" && type.slot in setOf("Tops","Bottoms")) -> .1
                else -> .62
            }
        } ?: 0.0
    }

    private fun layerUseful(weather: WeatherSituation?) = weather?.let { it.band in setOf("Cool","Cold") || it.rainExpected } ?: true

    private fun outfits(ranked: List<RankedGarment>, weather: WeatherSituation?, occasion: String, limit: Int): List<OutfitSuggestion> {
        if (limit <= 0) return emptyList()
        val slots = ranked.groupBy { it.item.category }
        val bases = slots["Dresses"].orEmpty().map { listOf(it) } +
            slots["Tops"].orEmpty().flatMap { top -> slots["Bottoms"].orEmpty().map { bottom -> listOf(top,bottom) } }
        val shoes = slots["Footwear"].orEmpty()
        val layer = slots["Outerwear"]?.firstOrNull()?.takeIf { weather != null && layerUseful(weather) }
        return bases.flatMap { base ->
            shoes.map { shoe ->
                val outfit = base + shoe + listOfNotNull(layer)
                // Average per piece so that dresses compete fairly with separates.
                val score = outfit.map { it.score }.average()
                outfit to score
            }
        }.sortedByDescending { it.second }.take(limit).map { (outfit, _) ->
            val items = outfit.map { it.item }
            val reason = outfit.map { it.reason }.distinct().take(2).joinToString(" ")
            OutfitSuggestion(items, reason, occasion.ifBlank { "Casual Outing" })
        }
    }

    private fun assess(catalog: List<ClothingItemEntity>, weather: WeatherSituation?, occasion: String, styles: String,
                       pieces: List<ScanPiece>): String {
        val preferences = styles.split('|').filter(String::isNotBlank)
        val comparable = catalog.filter { item -> pieces.any {
            val type = GarmentType.fromCatalog(item)
            type.slot == it.type.slot && type.family == it.type.family
        } }
        val notes = mutableListOf<String>()
        if (weather == null) notes += "Current weather is unavailable."
        else {
            val warmLayer = pieces.firstOrNull { it.type in setOf(GarmentType.HOODIE, GarmentType.COAT, GarmentType.SWEATER,
                GarmentType.SWEATSHIRT, GarmentType.CARDIGAN) }
            notes += "Current conditions are ${weather.label.lowercase()} at ${weather.temperature.roundToInt()}°C."
            if (warmLayer != null && weather.band == "Hot") {
                notes += "Your ${warmLayer.type.title.lowercase()} may feel warm. Consider a lighter layer."
            }
            if (weather.rainExpected) {
                notes += "Rain is possible. Consider rain-ready footwear and a light protective layer."
            } else if (weather.band in setOf("Cool","Cold") && pieces.none { it.type.slot == "Outerwear" }) {
                notes += "A removable layer may help outdoors."
            }
        }
        if (preferences.isNotEmpty()) {
            val match = comparable.firstOrNull { it.style in preferences }
            notes += if (match != null) "Similar catalog pieces fit your ${match.style.lowercase()} preference."
                else "Your preferred styles (${preferences.joinToString()}) guide the suggestions."
        }
        if (occasion.isNotBlank()) notes += if (comparable.any { occasion in it.occasions })
            "FITME has similar pieces tagged for ${occasion.lowercase()}." else "Suggestions use your ${occasion.lowercase()} occasion."
        val colors = pieces.mapNotNull { it.color }.distinct()
        if (colors.size >= 2 && GarmentColors.coordinates(colors[0],colors[1])) {
            notes += "${colors[0]} and ${colors[1].lowercase()} coordinate in this palette."
        }
        return notes.joinToString(" ")
    }
}
