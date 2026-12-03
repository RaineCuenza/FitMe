package com.fitme.app.ui.scanner

import android.graphics.BitmapFactory
import androidx.core.graphics.toColorInt
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.fitme.app.domain.scanner.*
import com.fitme.app.ui.viewmodel.ScannerViewModel
import com.fitme.app.ui.wireframe.FitPageHeader
import java.io.File
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScannerScreen(vm: ScannerViewModel, onBack: () -> Unit, onCamera: () -> Unit, onHistory: () -> Unit, onFavorites: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    var consent by rememberSaveable(state.photo?.path) { mutableStateOf(false) }
    var crop by remember { mutableStateOf(false) }
    var visualItem by remember { mutableStateOf<DetectedClothingItem?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let { vm.acceptPhoto(it) } }
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    fun open(url: String) = openShoppingLink(context, url, vm::showError)
    val exitScanner = { vm.newScan(); onBack() }
    BackHandler(onBack = exitScanner)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { FitPageHeader("AI Style Scanner", onBack = exitScanner) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onHistory, enabled = !state.busy) { Icon(Icons.Outlined.History, null); Text(" History") }
                OutlinedButton(onClick = onFavorites, enabled = !state.busy) { Icon(Icons.Outlined.FavoriteBorder, null); Text(" Saved products") }
            }
        }
        if (state.photo == null && state.record == null) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(40.dp))
                        Text("Discover the details in your look", style = MaterialTheme.typography.headlineMedium)
                        Text("Capture your outfit in good light. Include shoes and accessories for more useful styling suggestions.")
                        Button(onClick = onCamera, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) { Text("Take a photo") }
                        OutlinedButton(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) { Text("Choose from gallery") }
                    }
                }
            }
            item { Text("You choose when to send a photo. FitMe removes image metadata and keeps photos in temporary app storage. Saved history contains analysis and shopping details, not photos.", style = MaterialTheme.typography.bodyMedium) }
        }
        state.photo?.let { photo ->
            item { Text(if (state.record == null) "Review your outfit photo" else "Outfit Analysis", style = MaterialTheme.typography.headlineMedium) }
            item { AsyncImage(photo, "Selected outfit photo", Modifier.fillMaxWidth().heightIn(max = 440.dp).aspectRatio(.8f).clip(RoundedCornerShape(24.dp)), contentScale = ContentScale.Fit) }
            if (state.record == null && !state.busy) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { crop = true }) { Text("Crop photo") }
                        TextButton(onClick = vm::newScan) { Text("Retake / replace") }
                    }
                }
                item {
                    Card {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Before you analyze", style = MaterialTheme.typography.titleMedium)
                            Text("This photo and your style preferences will be sent to Google's Gemini service through Firebase AI Logic. When shopping is connected, detected clothing search terms also go to SerpApi for similar products. Free-tier submissions may be used to improve Google's products. Avoid including private details or other people. Provider retention follows its terms; deleting FitMe history does not delete provider records.")
                            TextButton(onClick = { open("https://ai.google.dev/gemini-api/terms") }) { Text("Read Gemini service terms") }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(consent, { consent = it })
                                Text("I consent to sending this photo for AI analysis.", modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
                item { Button(onClick = { vm.analyze(consent) }, enabled = consent, modifier = Modifier.fillMaxWidth()) { Text("Confirm & analyze outfit") } }
            }
        }
        if (state.busy) item {
            Card {
                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(state.activity, style = MaterialTheme.typography.titleMedium)
                    repeat(3) { Box(Modifier.fillMaxWidth(if (it == 2) .65f else 1f).height(18.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(6.dp))) }
                    TextButton(onClick = vm::cancel) { Text("Cancel") }
                }
            }
        }
        state.error?.let { message -> item { Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) { Text(message, Modifier.padding(16.dp)) } } }
        state.notice?.let { item { Text(it, color = MaterialTheme.colorScheme.primary) } }
        state.record?.let { record ->
            val analysis = record.analysis
            val savedUrls = state.favorites.map { it.url }.toSet()
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(if (analysis.status == AnalysisStatus.OK) "Your style, decoded" else "Let's try another photo", style = MaterialTheme.typography.headlineMedium)
                    if (state.photo == null) Text("Saved analysis · photos are not retained in history.", style = MaterialTheme.typography.bodySmall)
                    if (analysis.message.isNotBlank()) Text(analysis.message)
                    if (analysis.status == AnalysisStatus.OK) {
                        Text(analysis.aesthetic, style = MaterialTheme.typography.bodyLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            (analysis.styleTags.ifEmpty { analysis.occasions }).forEach { tag ->
                                Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                                    Text(tag, Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                        Text("AI suggestions may be inaccurate. Review the details before shopping.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (analysis.palette.isNotEmpty()) item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Detected color palette", style = MaterialTheme.typography.titleMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        analysis.palette.forEach { color ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(Modifier.size(24.dp).background(Color(color.hex.toColorInt()), CircleShape))
                                Text(color.name, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
            if (analysis.items.isNotEmpty()) item { Text("Identified pieces", style = MaterialTheme.typography.titleLarge) }
            items(analysis.items, key = { "item_${it.id}" }) { item ->
                OutlinedCard {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(item.name, style = MaterialTheme.typography.titleMedium)
                        Text(listOf(item.color, item.pattern, item.fit, item.silhouette).filter { it.isNotBlank() }.distinct().joinToString(" · "))
                        Text(item.description, style = MaterialTheme.typography.bodyMedium)
                        Text("Style: ${item.style}", style = MaterialTheme.typography.bodySmall)
                        item.brand?.let { Text("Visible brand: $it — ${item.brandEvidence}", style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
            if (analysis.items.isNotEmpty()) item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Shop This Look", style = MaterialTheme.typography.headlineMedium)
                    Text("Explore similar items for each piece in your outfit. Marketplace searches are always available.")
                }
            }
            items(analysis.items, key = { "shopping_${it.id}" }) { item ->
                ShoppingItemSection(item, record.shopping.firstOrNull { it.itemId == item.id },
                    state.shoppingStatus[item.id] ?: com.fitme.app.ui.viewmodel.ItemShoppingState(),
                    vm.visualSearchConfigured, state.busy, savedUrls,
                    onSearch = { vm.searchProducts(item, refresh = true) }, onOpen = ::open,
                    onFavorite = vm::toggleFavorite, onSaveSearch = { vm.favorite(it, item) },
                    onCopy = { clipboard.setText(AnnotatedString(ShoppingSearch.query(item))) },
                    onVisualSearch = if (state.photo != null && vm.visualSearchConfigured) ({ visualItem = item }) else null)
            }
            if (analysis.recommendations.isNotEmpty()) item {
                Text("Complete the Look", style = MaterialTheme.typography.headlineMedium)
                Text("Optional styling ideas and complementary pieces.", style = MaterialTheme.typography.bodyMedium)
            }
            items(analysis.recommendations, key = { "advice_${analysis.recommendations.indexOf(it)}" }) { recommendation ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(recommendation.title, style = MaterialTheme.typography.titleMedium)
                        Text(recommendation.advice)
                        if (recommendation.searchKeywords.isNotEmpty()) {
                            Text("Search for: ${recommendation.searchKeywords.joinToString(" ")}", style = MaterialTheme.typography.bodySmall)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                ShoppingSearch.links(recommendation.searchKeywords.joinToString(" ")).forEach { link ->
                                    TextButton(onClick = { open(link.url) }) { Text("Search ${link.marketplace.removeSuffix(" Philippines")}") }
                                }
                            }
                        }
                    }
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = vm::saveScan, enabled = !state.busy && !state.historySaved, modifier = Modifier.fillMaxWidth()) { Text(if (state.historySaved) "Saved to history" else "Save outfit analysis") }
                    OutlinedButton(onClick = onFavorites, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) { Text("View saved products") }
                    OutlinedButton(onClick = vm::newScan, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) { Text("Scan another outfit") }
                }
            }
        }
    }
    if (crop && state.photo != null) CropDialog(state.photo!!, null, false, { crop = false }) { region -> crop = false; vm.crop(region) }
    visualItem?.let { item -> state.photo?.let { photo ->
        CropDialog(photo, item.region, true, { visualItem = null }) { region -> visualItem = null; vm.visualSearch(item, region, consented = true) }
    } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun CropDialog(photo: File, initial: BoundingRegion?, external: Boolean, onDismiss: () -> Unit, onConfirm: (BoundingRegion) -> Unit) {
    var horizontal by remember { mutableStateOf((initial?.left?.toFloat() ?: 0f)..(initial?.right?.toFloat() ?: 1f)) }
    var vertical by remember { mutableStateOf((initial?.top?.toFloat() ?: 0f)..(initial?.bottom?.toFloat() ?: 1f)) }
    var consent by remember { mutableStateOf(false) }
    val aspect = remember(photo) { val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(photo.path, o); o.outWidth.toFloat() / o.outHeight.coerceAtLeast(1) }
    val region = BoundingRegion(horizontal.start.toDouble(), vertical.start.toDouble(), horizontal.endInclusive.toDouble(), vertical.endInclusive.toDouble())
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (external) "Select the clothing item" else "Crop your photo") }, text = {
        androidx.compose.foundation.lazy.LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Box(Modifier.fillMaxWidth().aspectRatio(aspect.coerceAtLeast(.1f))) {
                    AsyncImage(photo, "Crop preview", Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                    Canvas(Modifier.fillMaxSize()) {
                        drawRect(Color(0xFF00E5C7), Offset(horizontal.start * size.width, vertical.start * size.height),
                            Size((horizontal.endInclusive-horizontal.start) * size.width, (vertical.endInclusive-vertical.start) * size.height), style = Stroke(3.dp.toPx()))
                    }
                }
            }
            item { Text("Left and right edges"); RangeSlider(horizontal, { horizontal = it }, valueRange = 0f..1f) }
            item { Text("Top and bottom edges"); RangeSlider(vertical, { vertical = it }, valueRange = 0f..1f) }
            if (external) item {
                Text("Only this crop will be sent through FitMe's secure proxy to SerpApi and Google Lens. SerpApi's upload reference expires after 10 minutes; provider logs may be retained under their policies. Results may include links and images from other stores.")
                Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(consent, { consent = it }); Text("I consent to visual product search.", Modifier.weight(1f)) }
            }
        }
    }, confirmButton = { TextButton(onClick = { onConfirm(region) }, enabled = region.valid() && (!external || consent)) { Text(if (external) "Search this crop" else "Apply crop") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

@Composable fun ScanHistoryScreen(vm: ScannerViewModel, onBack: () -> Unit, onOpen: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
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
