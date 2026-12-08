package com.fitme.app.domain.scanner

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.URI
import java.net.URLEncoder

@Serializable enum class AnalysisStatus { OK, UNCLEAR, NO_CLOTHING }
@Serializable enum class ClothingCategory { TOP, BOTTOM, DRESS, OUTERWEAR, SHOES, BAG, ACCESSORY }
@Serializable data class BoundingRegion(val left: Double, val top: Double, val right: Double, val bottom: Double) {
    fun valid() = listOf(left, top, right, bottom).all { it.isFinite() && it in 0.0..1.0 } && right - left >= .01 && bottom - top >= .01
}
@Serializable data class DetectedClothingItem(
    val id: String, val name: String, val category: ClothingCategory, val color: String,
    val pattern: String, val style: String, val silhouette: String, val description: String,
    val brand: String? = null, val brandEvidence: String? = null, val searchKeywords: List<String>,
    val region: BoundingRegion? = null, val fit: String = ""
)
@Serializable data class ColorSwatch(val name: String, val hex: String)
@Serializable data class StylingRecommendation(val title: String, val advice: String, val itemIds: List<String>, val searchKeywords: List<String> = emptyList())
@Serializable data class OutfitAnalysis(
    val status: AnalysisStatus, val message: String, val aesthetic: String,
    val occasions: List<String>, val palette: List<ColorSwatch>,
    val items: List<DetectedClothingItem>, val recommendations: List<StylingRecommendation>, val styleTags: List<String> = emptyList()
)
@Serializable data class ScanRecord(val id: String, val createdAtMillis: Long, val model: String, val analysis: OutfitAnalysis,
    val shopping: List<ItemShoppingSnapshot> = emptyList())
@Serializable data class SimilarProduct(
    val title: String, val url: String, val source: String?, val thumbnail: String? = null,
    val price: String? = null, val currency: String? = null, val inStock: Boolean? = null,
    val rating: Double? = null, val reviews: Int? = null, val description: String? = null,
    val destinationKind: String = "PRODUCT"
)
@Serializable data class ProductMatches(val products: List<SimilarProduct>, val provider: String = "SerpApi / Google Lens",
    val fetchedAtMillis: Long = 0, val notice: String? = null)
@Serializable data class SavedProduct(
    val id: String, val title: String, val url: String, val kind: String,
    val source: String, val savedAtMillis: Long, val product: SimilarProduct? = null
)

data class MarketplaceSearch(val marketplace: String, val keywords: String, val url: String)
object ShoppingSearch {
    fun catalogKeywords(item: com.fitme.app.data.local.ClothingItemEntity): String {
        val type = GarmentType.fromCatalog(item)
        val name = item.name.trim()
        val typeWords = if (type.aliases.any { name.contains(it, ignoreCase = true) }) "" else type.title
        return listOf(item.color, name, typeWords, item.style).flatMap { it.split(Regex("\\s+")) }
            .filter(String::isNotBlank).distinctBy(String::lowercase).joinToString(" ")
    }
    fun shopeeUrl(keywords: String): String {
        val query = keywords.replace(Regex("\\s+"), " ").trim().take(240)
        return "https://shopee.ph/search?keyword=${URLEncoder.encode(query, "UTF-8")}"
    }
    fun query(item: DetectedClothingItem): String = item.searchKeywords.joinToString(" ").trim()
        .ifBlank { "${item.color} ${item.name} ${item.silhouette}" }.replace(Regex("\\s+"), " ").take(240)
    fun links(item: DetectedClothingItem) = links(query(item))
    fun links(keywords: String): List<MarketplaceSearch> {
        val query = keywords.replace(Regex("\\s+"), " ").take(240).trim()
        if (query.isBlank()) return emptyList()
        val encoded = URLEncoder.encode(query, "UTF-8")
        return listOf(
            MarketplaceSearch("Shopee Philippines", query, shopeeUrl(query)),
            MarketplaceSearch("Lazada Philippines", query, "https://www.lazada.com.ph/catalog/?q=$encoded"),
            MarketplaceSearch("Zalora Philippines", query, "https://www.zalora.com.ph/catalog/?q=$encoded"),
            MarketplaceSearch("Google Shopping", query, "https://www.google.com.ph/search?q=$encoded&udm=28")
        )
    }
    fun safeWebUrl(url: String): Boolean = runCatching {
        val uri = URI(url)
        val host = uri.host?.lowercase().orEmpty()
        url.length <= 2048 && url.none { it.isWhitespace() || it.isISOControl() || it == '\\' } &&
            uri.scheme == "https" && host.contains('.') && !host.endsWith('.') && !host.contains(':') &&
            !host.matches(Regex("[0-9.]+")) && !host.endsWith(".local") && !host.endsWith(".localhost") &&
            !host.endsWith(".internal") && !host.endsWith(".test") && !host.endsWith(".invalid") &&
            uri.userInfo == null && uri.port in listOf(-1, 443) &&
            !Regex("(?:^|&)(?:api_key|access_token)=", RegexOption.IGNORE_CASE).containsMatchIn(uri.rawQuery.orEmpty())
    }.getOrDefault(false)
    fun safeProductUrl(url: String): Boolean = safeWebUrl(url) && runCatching {
        val uri = URI(url)
        !Regex("(^|\\.)(google\\.[a-z.]+|serpapi\\.com|youtube\\.com|pinterest\\.[a-z.]+|facebook\\.com|instagram\\.com)$").containsMatchIn(uri.host.lowercase()) &&
            uri.path.isNotBlank() && uri.path != "/" && !Regex("^/(search|catalog)(/|$)", RegexOption.IGNORE_CASE).containsMatchIn(uri.path)
    }.getOrDefault(false)
}

object AnalysisCodec {
    val json = Json { ignoreUnknownKeys = false; isLenient = false; explicitNulls = false }
    fun decode(raw: String): OutfitAnalysis {
        require(raw.length <= 60_000) { "Analysis response is too large. Try again." }
        return validate(json.decodeFromString<OutfitAnalysis>(raw))
    }
    fun validate(value: OutfitAnalysis): OutfitAnalysis {
        fun text(s: String, max: Int = 600, empty: Boolean = false) {
            require((empty || s.isNotBlank()) && s.length <= max && s.none { it.isISOControl() && it != '\n' }) { "Analysis contains invalid text. Try again." }
        }
        text(value.message, empty = true); text(value.aesthetic, empty = value.status != AnalysisStatus.OK)
        require(value.items.size <= 20 && value.recommendations.size <= 12 && value.palette.size <= 10 && value.occasions.size <= 10 && value.styleTags.size <= 8)
        value.styleTags.forEach { text(it, 60) }
        require(value.items.map { it.id }.distinct().size == value.items.size)
        require(if (value.status == AnalysisStatus.OK) value.items.isNotEmpty() else value.items.isEmpty() && value.recommendations.isEmpty())
        value.occasions.forEach { text(it, 80) }
        value.palette.forEach { text(it.name, 60); require(it.hex.matches(Regex("#[a-fA-F0-9]{6}"))) }
        value.items.forEach { item ->
            require(item.id.matches(Regex("[A-Za-z0-9_-]{1,40}")))
            listOf(item.name,item.color,item.pattern,item.style,item.silhouette).forEach { text(it, 120) }
            text(item.description)
            text(item.fit, 120, empty = true)
            require(item.searchKeywords.size in 1..8)
            item.searchKeywords.forEach { text(it, 80) }
            require(item.region == null || item.region.valid())
            require(item.brand == null || !item.brandEvidence.isNullOrBlank())
            item.brand?.let { text(it, 100) }; item.brandEvidence?.let { text(it, 250) }
        }
        val ids = value.items.map { it.id }.toSet()
        value.recommendations.forEach {
            text(it.title, 120); text(it.advice); require(it.itemIds.size <= 20 && ids.containsAll(it.itemIds))
            require(it.searchKeywords.size <= 8); it.searchKeywords.forEach { keyword -> text(keyword, 80) }
        }
        return value
    }
}
