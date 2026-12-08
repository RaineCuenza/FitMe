package com.fitme.app.ui.scanner

import android.app.DatePickerDialog
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fitme.app.data.local.ClothingItemEntity
import com.fitme.app.domain.recommendation.WeatherSituation
import com.fitme.app.ui.viewmodel.OutfitViewModel
import com.fitme.app.ui.wireframe.FitItemArt
import com.fitme.app.ui.wireframe.FitPageHeader
import com.fitme.app.ui.wireframe.FitPrimaryButton
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val occasions = listOf("Casual", "School", "Work", "Formal Outing")
private val styleChoices = listOf("Minimalist", "Smart Casual", "Chic", "Streetwear", "Coastal Wellness")

data class MixAndMatchCombo(
    val title: String,
    val description: String,
    val items: List<ClothingItemEntity>,
    val reason: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MixAndMatchScreen(
    baseItem: ClothingItemEntity,
    catalog: List<ClothingItemEntity>,
    weather: WeatherSituation?,
    outfitViewModel: OutfitViewModel,
    onBack: () -> Unit,
    onSaved: () -> Unit
) {
    val context = LocalContext.current
    var selectedOccasion by remember { mutableStateOf("Casual") }
    var selectedStyle by remember { mutableStateOf(baseItem.style.ifBlank { "Minimalist" }) }
    var optionIndex by remember { mutableIntStateOf(0) }
    var seed by remember { mutableIntStateOf(1) }

    // Overridden item slots by category (for individual replace ↺)
    var replacedMap by remember { mutableStateOf(mapOf<String, ClothingItemEntity>()) }

    // Generate 3 Ranked Combinations based on base item & catalog
    val combinations = remember(baseItem, catalog, weather, selectedOccasion, selectedStyle, seed) {
        generateMixCombinations(baseItem, catalog, weather, selectedOccasion, selectedStyle, seed)
    }

    val currentCombo = combinations.getOrElse(optionIndex) { combinations.first() }

    // Merge base combo items with user's slot overrides
    val displayItems = remember(currentCombo, replacedMap) {
        currentCombo.items.map { item ->
            if (item.id == baseItem.id) item else replacedMap[item.category] ?: item
        }
    }

    var showStyleDropdown by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            FitPageHeader("Mix & Match", onBack = onBack)

            // 1. Scanned / Base Item Banner
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    FitItemArt(baseItem, Modifier.size(72.dp).clip(RoundedCornerShape(14.dp)))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "YOUR SCANNED ITEM",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            letterSpacing = 1.2.sp
                        )
                        Text(
                            baseItem.name,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            "${baseItem.color} · ${baseItem.style}",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Outlined.Lock, null, Modifier.size(13.dp), tint = MaterialTheme.colorScheme.primary)
                            Text("Base item locked", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }

            // 2. Weather & Preferences Controls
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // Weather Badge
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(
                                if (weather?.rainExpected == true) Icons.Outlined.WaterDrop else Icons.Outlined.WbSunny,
                                null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                weather?.let { "${it.temperature.toInt()}°C · ${it.label}" } ?: "32°C · Sunny",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp
                            )
                        }
                        Text("Live weather context", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    // Occasion Choice Chips
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Occasion", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (occ in occasions) {
                                FilterChip(
                                    selected = selectedOccasion == occ,
                                    onClick = { selectedOccasion = occ; replacedMap = emptyMap() },
                                    label = { Text(occ, fontSize = 11.sp) }
                                )
                            }
                        }
                    }

                    // Style Preference Selector
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Preferred style", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Box {
                            OutlinedButton(
                                onClick = { showStyleDropdown = true },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text(selectedStyle, fontSize = 13.sp)
                                    Icon(Icons.Outlined.ArrowDropDown, null)
                                }
                            }
                            DropdownMenu(expanded = showStyleDropdown, onDismissRequest = { showStyleDropdown = false }) {
                                styleChoices.forEach { st ->
                                    DropdownMenuItem(
                                        text = { Text(st) },
                                        onClick = {
                                            selectedStyle = st
                                            showStyleDropdown = false
                                            replacedMap = emptyMap()
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. Combination Options Selector (01 / 02 / 03)
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("SUGGESTED COMBINATION", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, letterSpacing = 1.sp)
                    Text(currentCombo.title, fontFamily = FontFamily.Serif, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                }
                Text("0${optionIndex + 1} / 0${combinations.size}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            }

            // Tabs to switch options
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                combinations.forEachIndexed { idx, combo ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (optionIndex == idx) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .weight(1f)
                            .clickable {
                                optionIndex = idx
                                replacedMap = emptyMap()
                            }
                    ) {
                        Box(Modifier.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                            Text(
                                "Option ${idx + 1}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (optionIndex == idx) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // 4. 2x2 Grid of Combination Clothing Items
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val chunks = displayItems.chunked(2)
                chunks.forEach { rowItems ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        rowItems.forEach { item ->
                            val isBase = item.id == baseItem.id
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                                        FitItemArt(item, Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)))

                                        // Action icon top end: Lock for base item, Replace ↺ for others
                                        Surface(
                                            shape = CircleShape,
                                            color = if (isBase) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(4.dp)
                                                .clickable(enabled = !isBase) {
                                                    val next = cycleNextItem(item, catalog)
                                                    if (next != null) {
                                                        replacedMap = replacedMap + (item.category to next)
                                                    }
                                                }
                                        ) {
                                            Icon(
                                                imageVector = if (isBase) Icons.Outlined.Lock else Icons.Outlined.Sync,
                                                contentDescription = if (isBase) "Locked base item" else "Replace item",
                                                tint = if (isBase) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(6.dp).size(14.dp)
                                            )
                                        }
                                    }

                                    Column {
                                        Text(
                                            item.category,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            item.name,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                        if (rowItems.size == 1) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }

            // 5. "Why this outfit works" Card
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.Lightbulb, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Text(
                            "Why this outfit works",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Text(
                        currentCombo.reason,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }

            // 6. Regenerate Button
            OutlinedButton(
                onClick = {
                    seed += 1
                    replacedMap = emptyMap()
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Generate Another Outfit")
            }
        }

        // Bottom Action Bar (Save Outfit & Plan Calendar)
        Surface(shadowElevation = 8.dp) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        val suggestion = com.fitme.app.domain.recommendation.OutfitSuggestion(
                            items = displayItems,
                            reason = currentCombo.reason,
                            occasion = selectedOccasion
                        )
                        outfitViewModel.saveSuggestion(suggestion) {
                            Toast.makeText(context, "Outfit saved to Favorites!", Toast.LENGTH_SHORT).show()
                            onSaved()
                        }
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Outlined.FavoriteBorder, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Save Outfit", fontSize = 13.sp)
                }

                FitPrimaryButton(
                    "Add to Calendar",
                    Modifier.weight(1f),
                    onClick = {
                        val today = LocalDate.now()
                        DatePickerDialog(
                            context,
                            { _, y, m, d ->
                                val date = LocalDate.of(y, m + 1, d)
                                val suggestion = com.fitme.app.domain.recommendation.OutfitSuggestion(
                                    items = displayItems,
                                    reason = currentCombo.reason,
                                    occasion = selectedOccasion
                                )
                                outfitViewModel.saveSuggestion(suggestion) {
                                    outfitViewModel.plan(1L, date.toString())
                                    Toast.makeText(context, "Outfit scheduled for $date", Toast.LENGTH_SHORT).show()
                                    onSaved()
                                }
                            },
                            today.year,
                            today.monthValue - 1,
                            today.dayOfMonth
                        ).show()
                    }
                )
            }
        }
    }
}

/** Cycle to the next compatible catalog item in the same category */
private fun cycleNextItem(current: ClothingItemEntity, catalog: List<ClothingItemEntity>): ClothingItemEntity? {
    val matches = catalog.filter { it.category == current.category }
    if (matches.size <= 1) return null
    val currentIndex = matches.indexOfFirst { it.id == current.id }
    val nextIndex = (currentIndex + 1) % matches.size
    return matches[nextIndex]
}

/** Helper function generating 3 distinct ranked Mix & Match combinations featuring the base item */
private fun generateMixCombinations(
    base: ClothingItemEntity,
    catalog: List<ClothingItemEntity>,
    weather: WeatherSituation?,
    occasion: String,
    style: String,
    seed: Int
): List<MixAndMatchCombo> {
    val categoryMap = catalog.groupBy { it.category }

    // Helper to find compatible item for a slot
    fun pickItem(slot: String, fallbackIndex: Int): ClothingItemEntity? {
        val candidates = categoryMap[slot].orEmpty()
        if (candidates.isEmpty()) return null
        val filtered = candidates.filter {
            (occasion.isBlank() || it.occasions.isEmpty() || occasion in it.occasions) &&
            (style.isBlank() || it.style.isBlank() || it.style == style)
        }.ifEmpty { candidates }
        return filtered[(fallbackIndex + seed) % filtered.size]
    }

    val top = if (base.category == "Tops") base else pickItem("Tops", 0) ?: base
    val bottom = if (base.category == "Bottoms") base else pickItem("Bottoms", 1) ?: base
    val footwear = if (base.category == "Footwear") base else pickItem("Footwear", 0) ?: base
    val outerwear = if (base.category == "Outerwear") base else pickItem("Outerwear", 2)
    val accessory = if (base.category == "Accessories") base else pickItem("Accessories", 0)

    // Combination 1: Everyday Casual
    val combo1Items = buildList {
        add(top)
        if (base.category != "Dresses") add(bottom)
        add(footwear)
        accessory?.let { add(it) }
    }.distinctBy { it.id }

    // Combination 2: Weather & Seasonal Match
    val summerBottom = pickItem("Bottoms", 2) ?: bottom
    val summerShoe = pickItem("Footwear", 1) ?: footwear
    val combo2Items = buildList {
        add(top)
        if (base.category != "Dresses") add(summerBottom)
        add(summerShoe)
        accessory?.let { add(it) }
    }.distinctBy { it.id }

    // Combination 3: Smart Casual / Layered
    val dressyBottom = pickItem("Bottoms", 3) ?: bottom
    val dressyShoe = pickItem("Footwear", 2) ?: footwear
    val combo3Items = buildList {
        add(top)
        if (base.category != "Dresses") add(dressyBottom)
        add(dressyShoe)
        outerwear?.let { add(it) }
    }.distinctBy { it.id }

    return listOf(
        MixAndMatchCombo(
            title = "Casual Everyday Look",
            description = "Suitable for everyday activities, school, and casual outings.",
            items = combo1Items,
            reason = "A balanced palette coordinating ${base.name} with versatile essentials for everyday comfort."
        ),
        MixAndMatchCombo(
            title = "Seasonal Weather Outfit",
            description = "Optimal for current weather conditions and outdoor comfort.",
            items = combo2Items,
            reason = "Lightweight materials and complementary tones suited for ${weather?.label ?: "warm conditions"}."
        ),
        MixAndMatchCombo(
            title = "Smart & Structured Ensemble",
            description = "Polished combination for meetings, work, and semi-formal occasions.",
            items = combo3Items,
            reason = "Elevated silhouetting combining ${base.name} with crisp, tailored pieces."
        )
    )
}
