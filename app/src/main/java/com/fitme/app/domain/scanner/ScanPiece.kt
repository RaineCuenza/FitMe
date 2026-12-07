package com.fitme.app.domain.scanner

import com.fitme.app.data.local.ClothingItemEntity

/** The first 27 IDs are whole-item Fashionpedia labels. Parts (sleeves, zippers, etc.) are never pieces. */
enum class GarmentType(val title: String, val category: ClothingCategory, val family: Int, vararg val aliases: String) {
    SHIRT("Shirt or blouse", ClothingCategory.TOP, 0),
    TOP("Top", ClothingCategory.TOP, 1),
    SWEATER("Sweater", ClothingCategory.TOP, 2, "sweater"),
    CARDIGAN("Cardigan", ClothingCategory.OUTERWEAR, 3, "cardigan"),
    JACKET("Jacket", ClothingCategory.OUTERWEAR, 4, "jacket", "windbreaker"),
    VEST("Vest", ClothingCategory.OUTERWEAR, 5, "vest"),
    PANTS("Trousers", ClothingCategory.BOTTOM, 6, "trousers", "pants", "chinos"),
    SHORTS("Shorts", ClothingCategory.BOTTOM, 7, "shorts"),
    SKIRT("Skirt", ClothingCategory.BOTTOM, 8, "skirt"),
    COAT("Coat", ClothingCategory.OUTERWEAR, 9, "coat"),
    DRESS("Dress", ClothingCategory.DRESS, 10, "dress", "midi"),
    JUMPSUIT("Jumpsuit", ClothingCategory.DRESS, 11, "jumpsuit"),
    CAPE("Cape", ClothingCategory.OUTERWEAR, 12, "cape"),
    GLASSES("Glasses", ClothingCategory.ACCESSORY, 13, "sunglasses", "glasses"),
    HAT("Hat", ClothingCategory.ACCESSORY, 14, "cap", "hat"),
    HEADWEAR("Hair accessory or head covering", ClothingCategory.ACCESSORY, 15),
    TIE("Tie", ClothingCategory.ACCESSORY, 16),
    GLOVES("Gloves", ClothingCategory.ACCESSORY, 17),
    WATCH("Watch", ClothingCategory.ACCESSORY, 18, "watch", "wristwatch"),
    BELT("Belt", ClothingCategory.ACCESSORY, 19),
    LEG_WARMER("Leg warmer", ClothingCategory.ACCESSORY, 20),
    TIGHTS("Tights or stockings", ClothingCategory.ACCESSORY, 21),
    SOCKS("Socks", ClothingCategory.ACCESSORY, 22),
    SHOE("Shoe", ClothingCategory.SHOES, 23),
    BAG("Bag or wallet", ClothingCategory.BAG, 24, "bag", "tote", "wallet"),
    SCARF("Scarf", ClothingCategory.ACCESSORY, 25, "scarf"),
    UMBRELLA("Umbrella", ClothingCategory.ACCESSORY, 26),
    TSHIRT("T-shirt", ClothingCategory.TOP, 1, "tee", "t-shirt"),
    POLO("Polo shirt", ClothingCategory.TOP, 0, "polo"),
    BLOUSE("Blouse", ClothingCategory.TOP, 0, "blouse"),
    BUTTON_SHIRT("Shirt", ClothingCategory.TOP, 0, "shirt"),
    TANK("Tank top", ClothingCategory.TOP, 1, "tank"),
    HOODIE("Hoodie", ClothingCategory.OUTERWEAR, 1, "hoodie"),
    SWEATSHIRT("Sweatshirt", ClothingCategory.TOP, 1, "sweatshirt"),
    JEANS("Jeans", ClothingCategory.BOTTOM, 6, "jeans"),
    SNEAKERS("Sneakers", ClothingCategory.SHOES, 23, "sneakers"),
    RUNNING_SHOES("Running shoes", ClothingCategory.SHOES, 23, "running shoes"),
    SANDALS("Sandals", ClothingCategory.SHOES, 23, "sandals"),
    BOOTS("Boots", ClothingCategory.SHOES, 23, "boots"),
    LOAFERS("Loafers", ClothingCategory.SHOES, 23, "loafers"),
    SLIP_ONS("Slip-ons", ClothingCategory.SHOES, 23, "slip-ons"),
    ACCESSORY("Accessory", ClothingCategory.ACCESSORY, -1);

    val slot: String get() = category.catalogSlot
    companion object {
        val modelLabels = entries.take(27).associateBy { it.family }
        fun fromCatalog(item: ClothingItemEntity): GarmentType {
            val words = item.name.lowercase().split(' ').toSet()
            return entries.filter { it.slot == item.category }.firstOrNull { type ->
                type.aliases.any { if (' ' in it) item.name.contains(it, ignoreCase = true) else it in words }
            } ?: when (item.category) {
                "Tops" -> TOP
                "Bottoms" -> PANTS
                "Dresses" -> DRESS
                "Outerwear" -> JACKET
                "Footwear" -> SHOE
                else -> ACCESSORY
            }
        }
    }
}

val ClothingCategory.catalogSlot: String get() = when (this) {
    ClothingCategory.TOP -> "Tops"
    ClothingCategory.BOTTOM -> "Bottoms"
    ClothingCategory.DRESS -> "Dresses"
    ClothingCategory.OUTERWEAR -> "Outerwear"
    ClothingCategory.SHOES -> "Footwear"
    ClothingCategory.BAG, ClothingCategory.ACCESSORY -> "Accessories"
}

enum class PieceSource { MODEL, CONFIRMED, MANUAL }
data class ScanPiece(
    val id: String,
    val type: GarmentType,
    val color: String? = null,
    val region: BoundingRegion? = null,
    val score: Float? = null,
    val source: PieceSource = PieceSource.MANUAL,
    val needsConfirmation: Boolean = false
) {
    val name get() = listOfNotNull(color, type.title.lowercase()).joinToString(" ").replaceFirstChar { it.uppercase() }
    val searchTerms get() = listOfNotNull(color, when (type) {
        GarmentType.SHIRT -> "shirt blouse"
        GarmentType.BAG -> "bag wallet"
        else -> type.title
    }).joinToString(" ")
}

object GarmentColors {
    val choices = listOf("Black", "White", "Gray", "Navy", "Blue", "Teal", "Green", "Olive", "Yellow",
        "Orange", "Red", "Pink", "Purple", "Brown", "Beige")

    fun family(color: String?): String? = when (color?.lowercase()) {
        null, "" -> null
        "charcoal", "silver" -> "gray"
        "cream", "ivory" -> "white"
        "tan", "khaki", "stone", "sand" -> "beige"
        "denim blue", "sky blue", "dusty blue", "navy" -> "blue"
        "mint", "sage", "emerald", "forest green", "olive" -> "green"
        "burgundy" -> "red"
        "peach", "coral" -> "orange"
        "lavender" -> "purple"
        "butter yellow", "gold", "amber" -> "yellow"
        "rose" -> "pink"
        else -> color.lowercase()
    }
    fun coordinates(first: String, second: String): Boolean {
        val a = family(first)
        val b = family(second)
        return a == b || a in neutrals || b in neutrals || setOf(a, b) in complementary
    }
    private val neutrals = setOf("gray", "beige", "white", "black", "brown")
    private val complementary = setOf(setOf("blue", "orange"), setOf("green", "pink"), setOf("purple", "yellow"))
}
