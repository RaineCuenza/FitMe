package com.fitme.app.ui.scanner

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.fitme.app.data.local.ClothingItemEntity
import com.fitme.app.domain.recommendation.*
import com.fitme.app.domain.scanner.*
import com.fitme.app.ui.viewmodel.*
import com.fitme.app.ui.wireframe.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

@Composable
fun ScannerScreen(vm: ScannerViewModel, catalog: List<ClothingItemEntity>, weather: WeatherSituation?, occasion: String,
                  styles: String, onBack: () -> Unit, onHistory: () -> Unit, onFavorites: () -> Unit,
                  onAdd: (ClothingItemEntity) -> Unit, onBuild: (OutfitSuggestion) -> Unit, onSave: (OutfitSuggestion) -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val exit = { vm.newScan(); onBack() }
    BackHandler { if (state.busy) vm.cancel() else exit() }
    if (state.busy) {
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator()
            Text(state.activity, Modifier.padding(16.dp))
            TextButton(onClick = vm::cancel) { Text("Cancel") }
        }
        return
    }
    if (state.step == ScanStep.CAMERA) {
        Column(Modifier.fillMaxSize()) {
            state.error?.let { Text(it, Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.error) }
            CameraScreen(vm, exit, onHistory, onFavorites)
        }
        return
    }
    if (state.step == ScanStep.ARCHIVE) {
        val record = state.record ?: return
        ArchivedScan(record, state, vm, exit)
        return
    }
    var editing by remember(state.photo, state.step) { mutableStateOf<String?>(null) }
    var cropping by remember(state.photo, state.step) { mutableStateOf(false) }
    key(state.step) {
        var advice by remember(catalog, weather, occasion, styles, state.pieces) { mutableStateOf<OutfitAdvice?>(null) }
        if (state.step == ScanStep.RESULTS) LaunchedEffect(catalog, weather, occasion, styles, state.pieces) {
            advice = withContext(Dispatchers.Default) { OutfitRecommender.recommend(catalog, weather, occasion, styles, state.pieces) }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                FitPageHeader(when (state.step) {
                    ScanStep.PREVIEW -> "Preview photo"
                    ScanStep.REVIEW -> "Review clothing"
                    else -> "Scanned outfit"
                }, onBack = exit)
            }
            item { state.photo?.let { OutfitPhoto(it, state.pieces) } }
            state.error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
            state.notice?.let { item { Text(it, color = MaterialTheme.colorScheme.primary) } }
            if (state.step == ScanStep.PREVIEW) {
                item { Text("Check that the clothes and shoes are visible. Your photo is analyzed on this device.") }
                item { FitPrimaryButton("Analyze Outfit", Modifier.fillMaxWidth(), onClick = vm::analyze) }
                item { OutlinedButton(onClick = { cropping = true }, modifier = Modifier.fillMaxWidth()) { Text("Crop photo") } }
                item { OutlinedButton(onClick = vm::newScan, modifier = Modifier.fillMaxWidth()) { Text("Retake Photo") } }
            } else {
                state.warning?.let { item { Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = RoundedCornerShape(14.dp)) {
                    Text(it, Modifier.padding(14.dp))
                } } }
                if (state.step == ScanStep.REVIEW) {
                    item { Text(if (state.pieces.isNotEmpty())
                        "Review each item. Confirm uncertain types, or choose a more specific name and color."
                    else when (state.outcome) {
                        ScanOutcome.NO_CLOTHING -> "No recognizable clothing was found. Retake a clearer photo with the outfit visible, or add the items you can see manually."
                        ScanOutcome.FAILED -> "You can still add clothing manually or retake the photo. No automatic results were used."
                        else -> "No reviewed items remain. Add clothing manually or retake the photo."
                    }) }
                }
                items(state.pieces, key = { it.id }) { piece ->
                    PieceCard(piece, state.pieces.indexOf(piece) + 1, state.step == ScanStep.REVIEW,
                        onEdit = { editing = piece.id }, onRemove = { vm.remove(piece.id) },
                        onSaveSearch = { vm.favoriteSearch(piece.name, ShopeeSearch.uri(piece.searchTerms).toString()) })
                }
                if (state.step == ScanStep.REVIEW) {
                    item { OutlinedButton(onClick = { editing = "" }, enabled = state.pieces.size < 20) { Text("Add clothing manually") } }
                    item { Button(onClick = vm::finishReview, enabled = state.pieces.isNotEmpty() && state.pieces.none { it.needsConfirmation },
                        modifier = Modifier.fillMaxWidth()) { Text("View recommendations") } }
                } else {
                    item { OutlinedButton(onClick = vm::review) { Text("Edit detected clothing") } }
                    item { FitSection("Outfit assessment") }
                    val result = advice
                    if (result == null) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    else {
                        item { Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                            Text(result.assessment, Modifier.fillMaxWidth().padding(16.dp))
                        } }
                        item { FitSection("Complete your look") }
                        item { Text("Keep your reviewed items and add these catalog pieces.") }
                        result.completionNotice?.let { notice -> item { Text(notice) } }
                        if (result.complementary.isEmpty() && result.completionNotice == null)
                            item { Text("There are no suitable additions for the reviewed outfit. You can explore similar pieces below.") }
                        items(result.complementary, key = { "complete-${it.item.id}" }) {
                            RecommendationCard(it, onAdd, Modifier.testTag("completion-${it.item.id}"))
                        }
                        item { FitSection("Similar to your outfit") }
                        if (result.similar.isEmpty()) item { Text("There are no similar catalog pieces that meet these preferences.") }
                        items(result.similar, key = { "similar-${it.item.id}" }) { RecommendationCard(it,onAdd) }
                        item { FitSection("Alternative catalog outfit") }
                        item { Text("A separate full outfit from the catalog, ready for Builder or Favorites.") }
                        if (result.outfit == null) item { Text("The catalog has no complete outfit for these conditions and occasion.") }
                        items(result.recommended, key = { "outfit-${it.item.id}" }) { RecommendationCard(it, onAdd) }
                        result.outfit?.let { outfit -> item {
                            FitPrimaryButton("Add entire outfit to Builder", Modifier.fillMaxWidth()) { onBuild(outfit) }
                            TextButton(onClick = { onSave(outfit) }) { Text("Save outfit to Favorites") }
                        } }
                        item {
                            Text("Scan history saves the reviewed descriptions to your account. The photo stays on this device.",
                                style = MaterialTheme.typography.bodySmall)
                            TextButton(onClick = { vm.saveScan(result, occasion) }, enabled = !state.historySaved) {
                                Text(if (state.historySaved) "Analysis saved" else "Save outfit analysis")
                            }
                        }
                    }
                }
                item { OutlinedButton(onClick = vm::newScan, modifier = Modifier.fillMaxWidth()) {
                    Text(if (state.step == ScanStep.REVIEW) "Retake Photo" else "Scan Again")
                } }
            }
        }
    }
    if (cropping) state.photo?.let { photo ->
        CropDialog(photo, onDismiss = { cropping = false }, onCrop = { region ->
            cropping = false
            vm.crop(region)
        })
    }
    editing?.let { id -> PieceEditor(state.pieces.find { it.id == id }, onDismiss = { editing = null }) { type,color ->
        vm.edit(id.takeIf(String::isNotEmpty), type, color)
        editing = null
    } }
}

@Composable
private fun OutfitPhoto(file: File, pieces: List<ScanPiece>, crop: BoundingRegion? = null) {
    var imageSize by remember(file) { mutableStateOf(Size.Zero) }
    Box(Modifier.fillMaxWidth().height(278.dp).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
        AsyncImage(file, "Selected outfit", Modifier.fillMaxSize(), contentScale = ContentScale.Fit,
            onSuccess = { imageSize = it.painter.intrinsicSize })
        val accent = MaterialTheme.colorScheme.primary
        Canvas(Modifier.fillMaxSize()) {
            if (imageSize.width <= 0 || imageSize.height <= 0) return@Canvas
            val scale = minOf(size.width/imageSize.width, size.height/imageSize.height)
            val w = imageSize.width*scale
            val h = imageSize.height*scale
            val dx = (size.width-w)/2
            val dy = (size.height-h)/2
            if (crop != null) {
                val start = Offset(dx + crop.left.toFloat() * w, dy + crop.top.toFloat() * h)
                val frame = Size((crop.right - crop.left).toFloat() * w, (crop.bottom - crop.top).toFloat() * h)
                drawRect(Color.Black.copy(alpha = .75f), start, frame, style = Stroke(4.dp.toPx()))
                drawRect(Color.White, start, frame, style = Stroke(2.dp.toPx()))
            }
            val label = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.WHITE; textSize = 12.dp.toPx(); isFakeBoldText = true
                setShadowLayer(3f, 0f, 1f, android.graphics.Color.BLACK)
            }
            pieces.forEachIndexed { index, piece -> piece.region?.let { b ->
                val start = Offset(dx+b.left.toFloat()*w, dy+b.top.toFloat()*h)
                drawRect(accent,start,Size((b.right-b.left).toFloat()*w,(b.bottom-b.top).toFloat()*h),style = Stroke(2.dp.toPx()))
                drawContext.canvas.nativeCanvas.drawText((index+1).toString(),start.x+2.dp.toPx(),start.y+13.dp.toPx(),label)
            } }
        }
    }
}

@Composable
private fun CropDialog(file: File, onDismiss: () -> Unit, onCrop: (BoundingRegion) -> Unit) {
    var horizontal by remember(file) { mutableStateOf(0f..1f) }
    var vertical by remember(file) { mutableStateOf(0f..1f) }
    val region = BoundingRegion(horizontal.start.toDouble(), vertical.start.toDouble(),
        horizontal.endInclusive.toDouble(), vertical.endInclusive.toDouble())
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Crop photo") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutfitPhoto(file, emptyList(), region)
                Text("Left and right edges")
                RangeSlider(value = horizontal, onValueChange = { horizontal = it },
                    modifier = Modifier.semantics { contentDescription = "Horizontal crop" })
                Text("Top and bottom edges")
                RangeSlider(value = vertical, onValueChange = { vertical = it },
                    modifier = Modifier.semantics { contentDescription = "Vertical crop" })
            }
        },
        confirmButton = { TextButton(onClick = { onCrop(region) }, enabled = region.valid() &&
            (horizontal != 0f..1f || vertical != 0f..1f)) { Text("Apply crop") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

@Composable
private fun PieceCard(piece: ScanPiece, number: Int, review: Boolean, onEdit: () -> Unit, onRemove: () -> Unit, onSaveSearch: () -> Unit) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val title = if (piece.needsConfirmation) "Possible ${piece.name.lowercase()}" else piece.name
            Text("$number · $title", style = MaterialTheme.typography.titleMedium)
            Text(listOfNotNull(piece.type.slot, when (piece.source) {
                PieceSource.MANUAL -> "Added manually"
                PieceSource.CONFIRMED -> "Confirmed by you"
                PieceSource.MODEL -> piece.score?.let { "Model score ${(it * 100).roundToInt()}%" }
            }).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
            if (piece.needsConfirmation) Text("Category needs confirmation", color = MaterialTheme.colorScheme.error)
            if (review) Row {
                TextButton(onClick = onEdit) { Text(if (piece.needsConfirmation) "Confirm or correct" else "Edit") }
                TextButton(onClick = onRemove) { Text("Remove") }
            } else {
                ShopeeButton(piece.searchTerms)
                TextButton(onClick = onSaveSearch) { Text("Save shopping search") }
            }
        }
    }
}

@Composable
private fun PieceEditor(piece: ScanPiece?, onDismiss: () -> Unit, onSave: (GarmentType, String?) -> Unit) {
    val categories = listOf("Tops","Bottoms","Dresses","Outerwear","Footwear","Accessories")
    var slot by remember { mutableStateOf(piece?.type?.slot ?: "Tops") }
    var type by remember { mutableStateOf(piece?.type) }
    var color by remember { mutableStateOf(piece?.color) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (piece == null) "Add clothing" else "Review item") },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            EditorMenu("Category",slot,categories) { slot = it; type = null }
            val types = GarmentType.entries.filter { it.slot == slot }
            EditorMenu("Clothing type",type?.title ?: "Choose type",types.map { it.title }) { name -> type = types.first { it.title == name } }
            val unspecified = "Unspecified"
            EditorMenu("Color",color ?: unspecified,listOf(unspecified) + GarmentColors.choices) { color = it.takeIf { c -> c != unspecified } }
        } }, confirmButton = { TextButton(onClick = { type?.let { onSave(it,color) } }, enabled = type != null) { Text("Confirm item") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

@Composable
private fun EditorMenu(label: String, value: String, options: List<String>, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Text(label, style = MaterialTheme.typography.labelMedium)
    Box {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) { Text(value) }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }, modifier = Modifier.heightIn(max = 300.dp)) {
            options.forEach { option -> DropdownMenuItem(text = { Text(option) }, onClick = { onSelect(option); expanded = false }) }
        }
    }
}

@Composable
private fun RecommendationCard(entry: RankedGarment, onAdd: (ClothingItemEntity) -> Unit, modifier: Modifier = Modifier) {
    OutlinedCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FitItemArt(entry.item, Modifier.size(76.dp).clip(RoundedCornerShape(12.dp)))
                Column { Text(entry.item.category, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Text(entry.item.name, style = MaterialTheme.typography.titleMedium) }
            }
            Text(entry.reason, style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick = { onAdd(entry.item) }) { Text("Add to Outfit Builder") }
            ShopeeButton(ShopeeSearch.keywords(entry.item))
        }
    }
}

@Composable
private fun ArchivedScan(record: ScanRecord, state: ScannerState, vm: ScannerViewModel, back: () -> Unit) {
    val context = LocalContext.current
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { FitPageHeader("Saved analysis", onBack = back); Text(record.analysis.aesthetic, style = MaterialTheme.typography.titleLarge)
            Text(record.analysis.message); Text(record.analysis.occasions.joinToString(" · ")) }
        items(record.analysis.items) { piece ->
            OutlinedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp)) {
                Text(piece.name, style = MaterialTheme.typography.titleMedium)
                Text(listOf(piece.category.catalogSlot, piece.color, piece.pattern, piece.style, piece.silhouette, piece.fit)
                    .filter { it.isNotBlank() && it != "Not assessed" }.joinToString(" · "))
                Text(piece.description)
                ShopeeButton(ShoppingSearch.query(piece))
            } }
        }
        items(record.analysis.recommendations) { Text(it.title, style = MaterialTheme.typography.titleMedium); Text(it.advice) }
        record.shopping.forEach { snapshot -> items(snapshot.products) { product ->
            ProductCard(product,state.favorites.any { it.url == product.url },{ openShoppingLink(context,product.url,vm::showError) },
                { vm.toggleFavorite(product) },!state.busy, Modifier.fillMaxWidth())
        } }
        state.error?.let { item { Text(it,color = MaterialTheme.colorScheme.error) } }
        item { OutlinedButton(onClick = vm::newScan) { Text("Scan Again") } }
    }
}

@Composable fun ScanHistoryScreen(vm: ScannerViewModel, onBack: () -> Unit, onOpen: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(vm) { vm.refreshLibrary() }
    var deletion by remember { mutableStateOf<String?>(null) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { FitPageHeader("Scan history", onBack = onBack) }
        item { Text("Saved analyses and shopping snapshots. Photos are not retained. Showing the latest 100 scans."); TextButton(onClick = vm::refreshLibrary) { Text("Refresh") } }
        if (state.historyLoading || state.busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        state.historyError?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
        state.error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
        if (!state.historyLoading && state.history.isEmpty()) item { Text("No scans saved yet. Analyze an outfit and choose Save outfit analysis.") }
        items(state.history, key = { it.id }) { scan ->
            Card {
                Column(Modifier.padding(16.dp)) {
                    Text(scan.analysis.aesthetic.ifBlank { scan.analysis.status.name }, style = MaterialTheme.typography.titleMedium)
                    Text(if (scan.createdAtMillis > 0) DateFormat.getDateTimeInstance().format(Date(scan.createdAtMillis)) else "Syncing timestamp…")
                    Text("${scan.analysis.items.size} clothing items")
                    Row {
                        TextButton(onClick = { vm.openScan(scan); onOpen() }, enabled = !state.busy) { Text("View analysis") }
                        TextButton(onClick = { deletion = scan.id }, enabled = !state.busy) { Text("Delete") }
                    }
                }
            }
        }
        if (state.history.isNotEmpty()) item { TextButton(onClick = { deletion = "ALL" }, enabled = !state.busy) { Text("Delete all scan history") } }
    }
    deletion?.let { id -> AlertDialog(onDismissRequest = { deletion = null }, title = { Text("Delete scan history?") },
        text = { Text(if (id == "ALL") "All saved scans will be removed from your account, including older scans not displayed here. Shopping favorites remain saved." else "This scan will be removed from your account.") },
        confirmButton = { TextButton(onClick = { deletion = null; if (id == "ALL") vm.deleteAllScans() else vm.deleteScan(id) }) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { deletion = null }) { Text("Cancel") } }) }
}

@Composable fun ShoppingFavoritesScreen(vm: ScannerViewModel, onBack: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(vm) { vm.refreshLibrary() }
    val context = LocalContext.current
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { FitPageHeader("Shopping favorites", onBack = onBack); Text("Saved searches and similar products. Listed prices may change. Showing the latest 200 favorites."); TextButton(onClick = vm::refreshLibrary) { Text("Refresh") } }
        if (state.favoritesLoading || state.busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        state.favoritesError?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
        state.error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
        if (!state.favoritesLoading && state.favorites.isEmpty()) item { Text("Your shopping finds will appear here. Save a marketplace search or product after scanning a look.") }
        items(state.favorites, key = { it.id }) { saved ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (saved.savedAtMillis > 0) "Saved ${DateFormat.getDateInstance().format(Date(saved.savedAtMillis))}" else "Syncing saved time…", style = MaterialTheme.typography.bodySmall)
                if (saved.product != null) {
                    ProductCard(saved.product, true, { openShoppingLink(context, saved.url, vm::showError) }, { vm.deleteFavorite(saved.id) }, !state.busy, Modifier.fillMaxWidth())
                } else {
                    Card {
                        Column(Modifier.fillMaxWidth().padding(16.dp)) {
                            Text(saved.title, style = MaterialTheme.typography.titleMedium)
                            Text("${saved.source} · ${if (saved.kind == "SEARCH") "Marketplace search" else "Saved product link"}")
                            Row {
                                TextButton(onClick = { openShoppingLink(context, saved.url, vm::showError) }) { Text(if (saved.kind == "SEARCH") "Open search" else "Shop Now") }
                                TextButton(onClick = { vm.deleteFavorite(saved.id) }, enabled = !state.busy) { Text("Remove") }
                            }
                        }
                    }
                }
            }
        }
    }
}
