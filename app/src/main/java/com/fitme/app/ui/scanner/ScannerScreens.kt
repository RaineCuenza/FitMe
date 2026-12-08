package com.fitme.app.ui.scanner

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
fun ScannerScreen(
    vm: ScannerViewModel,
    catalog: List<ClothingItemEntity>,
    weather: WeatherSituation?,
    occasion: String,
    styles: String,
    onBack: () -> Unit,
    onHistory: () -> Unit,
    onFavorites: () -> Unit,
    onAdd: (ClothingItemEntity) -> Unit,
    onBuild: (OutfitSuggestion) -> Unit,
    onSave: (OutfitSuggestion) -> Unit,
    onMixAndMatch: (ClothingItemEntity) -> Unit = {}
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val exit = { vm.newScan(); onBack() }
    BackHandler { if (state.busy) vm.cancel() else exit() }

    if (state.busy) {
        Box(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 6.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    Modifier.padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Box(
                        Modifier
                            .size(64.dp)
                            .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            strokeWidth = 3.dp,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            "AI Analyzing Outfit",
                            fontFamily = FontFamily.Serif,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            state.activity,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                    TextButton(onClick = vm::cancel) {
                        Text("Cancel Analysis", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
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
        if (state.step == ScanStep.RESULTS) {
            LaunchedEffect(catalog, weather, occasion, styles, state.pieces) {
                advice = withContext(Dispatchers.Default) {
                    OutfitRecommender.recommend(catalog, weather, occasion, styles, state.pieces)
                }
            }
        }

        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                FitPageHeader(
                    when (state.step) {
                        ScanStep.PREVIEW -> "Preview Photo"
                        ScanStep.REVIEW -> "Review Clothing"
                        else -> "Scanned Outfit & Mix"
                    },
                    onBack = exit
                )
            }

            item { state.photo?.let { OutfitPhoto(it, state.pieces) } }

            state.error?.let { item { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp) } }
            state.notice?.let { item { Text(it, color = MaterialTheme.colorScheme.primary, fontSize = 13.sp) } }

            if (state.step == ScanStep.PREVIEW) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Outlined.AutoAwesome, null, tint = MaterialTheme.colorScheme.primary)
                            Column(Modifier.weight(1f)) {
                                Text("AI Outfit Recognition", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary, letterSpacing = 1.sp)
                                Text("Ensure garments are clearly visible. Photos are analyzed securely on your device.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                            }
                        }
                    }
                }
                item {
                    FitPrimaryButton(
                        "Analyze Outfit with AI",
                        Modifier.fillMaxWidth(),
                        onClick = vm::analyze
                    )
                }
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = { cropping = true },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Icon(Icons.Outlined.Crop, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Crop photo")
                        }
                        OutlinedButton(
                            onClick = vm::newScan,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Icon(Icons.Outlined.Refresh, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Retake Photo")
                        }
                    }
                }
            } else {
                state.warning?.let {
                    item {
                        Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = RoundedCornerShape(14.dp)) {
                            Text(it, Modifier.padding(14.dp), fontSize = 12.sp)
                        }
                    }
                }

                if (state.step == ScanStep.REVIEW) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(Icons.Outlined.CheckCircle, null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                                Text(
                                    if (state.pieces.isNotEmpty())
                                        "Review detected items below. Confirm uncertain types or tap Mix & Match to style them with catalog pieces."
                                    else when (state.outcome) {
                                        ScanOutcome.NO_CLOTHING -> "No recognizable clothing was found. Retake a clearer photo or add items manually."
                                        ScanOutcome.FAILED -> "Scan could not complete. Add clothing manually or retake the photo."
                                        else -> "No items remaining. Add clothing manually or retake the photo."
                                    },
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }
                }

                items(state.pieces, key = { it.id }) { piece ->
                    PieceCard(
                        piece = piece,
                        number = state.pieces.indexOf(piece) + 1,
                        onEdit = { editing = piece.id },
                        onRemove = { vm.remove(piece.id) },
                        onMixAndMatch = {
                            val match = catalog.firstOrNull { it.category == piece.type.slot }
                                ?: catalog.firstOrNull()
                            match?.let { onMixAndMatch(it) }
                        }
                    )
                }

                if (state.step == ScanStep.REVIEW) {
                    item {
                        OutlinedButton(
                            onClick = { editing = "" },
                            enabled = state.pieces.size < 20,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Add clothing manually")
                        }
                    }
                    item {
                        Button(
                            onClick = vm::finishReview,
                            enabled = state.pieces.isNotEmpty() && state.pieces.none { it.needsConfirmation },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("View Mix & Match Recommendations")
                        }
                    }
                } else {
                    item {
                        OutlinedButton(
                            onClick = vm::review,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Icon(Icons.Outlined.Edit, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Edit detected clothing")
                        }
                    }

                    item { FitSection("Outfit assessment") }

                    val result = advice
                    if (result == null) {
                        item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    } else {
                        item {
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Box(
                                            Modifier.size(36.dp).background(MaterialTheme.colorScheme.primary, CircleShape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Outlined.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(20.dp))
                                        }
                                        Column {
                                            Text("AI STYLE ASSESSMENT", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, letterSpacing = 1.2.sp)
                                            Text("Scan Insights", fontFamily = FontFamily.Serif, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                    Text(result.assessment, fontSize = 13.sp, lineHeight = 20.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                }
                            }
                        }

                        item { FitSection("Mix & Match: Complete your look") }
                        item { Text("Add these catalog pieces to pair with your scanned items.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        result.completionNotice?.let { notice -> item { Text(notice, fontSize = 12.sp) } }
                        if (result.complementary.isEmpty() && result.completionNotice == null) {
                            item { Text("Your scanned outfit already has main coverage! Explore similar recommendations below.", fontSize = 12.sp) }
                        }
                        items(result.complementary, key = { "complete-${it.item.id}" }) {
                            RecommendationCard(it, onAdd, Modifier.testTag("completion-${it.item.id}"))
                        }

                        item { FitSection("Similar to your outfit") }
                        if (result.similar.isEmpty()) {
                            item { Text("No similar catalog pieces match these exact preferences.", fontSize = 12.sp) }
                        }
                        items(result.similar, key = { "similar-${it.item.id}" }) { RecommendationCard(it, onAdd) }

                        item { FitSection("Mix & Match Outfit Suggestion") }
                        item { Text("A curated full look from your catalog ready to build or save.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        if (result.outfit == null) {
                            item { Text("No single catalog outfit matches all current filters.", fontSize = 12.sp) }
                        }
                        items(result.recommended, key = { "outfit-${it.item.id}" }) { RecommendationCard(it, onAdd) }

                        result.outfit?.let { outfit ->
                            item {
                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text("Full Mix & Match Look", fontFamily = FontFamily.Serif, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                                        FitLookComposition(outfit.items, Modifier.fillMaxWidth().height(180.dp))
                                        FitPrimaryButton("Open Mix & Match Look in Builder", Modifier.fillMaxWidth()) { onBuild(outfit) }
                                        TextButton(onClick = { onSave(outfit) }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                                            Icon(Icons.Outlined.FavoriteBorder, null, Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Save Outfit to Favorites")
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        "Save scan history to keep your reviewed outfit descriptions on your account.",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    TextButton(onClick = { vm.saveScan(result, occasion) }, enabled = !state.historySaved) {
                                        Icon(Icons.Outlined.BookmarkBorder, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (state.historySaved) "Analysis Saved" else "Save Outfit Analysis")
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    OutlinedButton(
                        onClick = vm::newScan,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Icon(Icons.Outlined.PhotoCamera, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (state.step == ScanStep.REVIEW) "Retake Photo" else "Scan Another Outfit")
                    }
                }
            }
        }
    }

    if (cropping) {
        state.photo?.let { photo ->
            CropDialog(photo, onDismiss = { cropping = false }, onCrop = { region ->
                cropping = false
                vm.crop(region)
            })
        }
    }

    editing?.let { id ->
        PieceEditor(state.pieces.find { it.id == id }, onDismiss = { editing = null }) { type, color ->
            vm.edit(id.takeIf(String::isNotEmpty), type, color)
            editing = null
        }
    }
}

@Composable
private fun OutfitPhoto(file: File, pieces: List<ScanPiece>, crop: BoundingRegion? = null) {
    var imageSize by remember(file) { mutableStateOf(Size.Zero) }
    Box(
        Modifier
            .fillMaxWidth()
            .height(280.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        AsyncImage(
            file,
            "Selected outfit photo",
            Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit,
            onSuccess = { imageSize = it.painter.intrinsicSize }
        )
        val accent = MaterialTheme.colorScheme.primary
        Canvas(Modifier.fillMaxSize()) {
            if (imageSize.width <= 0 || imageSize.height <= 0) return@Canvas
            val scale = minOf(size.width / imageSize.width, size.height / imageSize.height)
            val w = imageSize.width * scale
            val h = imageSize.height * scale
            val dx = (size.width - w) / 2
            val dy = (size.height - h) / 2

            if (crop != null) {
                val start = Offset(dx + crop.left.toFloat() * w, dy + crop.top.toFloat() * h)
                val frame = Size((crop.right - crop.left).toFloat() * w, (crop.bottom - crop.top).toFloat() * h)
                drawRect(Color.Black.copy(alpha = .7f), start, frame, style = Stroke(4.dp.toPx()))
                drawRect(Color.White, start, frame, style = Stroke(2.dp.toPx()))
            }

            val label = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.WHITE
                textSize = 12.dp.toPx()
                isFakeBoldText = true
                setShadowLayer(3f, 0f, 1f, android.graphics.Color.BLACK)
            }

            pieces.forEachIndexed { index, piece ->
                piece.region?.let { b ->
                    val start = Offset(dx + b.left.toFloat() * w, dy + b.top.toFloat() * h)
                    drawRect(accent, start, Size((b.right - b.left).toFloat() * w, (b.bottom - b.top).toFloat() * h), style = Stroke(2.dp.toPx()))
                    drawContext.canvas.nativeCanvas.drawText((index + 1).toString(), start.x + 4.dp.toPx(), start.y + 14.dp.toPx(), label)
                }
            }
        }
    }
}

@Composable
private fun CropDialog(file: File, onDismiss: () -> Unit, onCrop: (BoundingRegion) -> Unit) {
    var horizontal by remember(file) { mutableStateOf(0f..1f) }
    var vertical by remember(file) { mutableStateOf(0f..1f) }
    val region = BoundingRegion(
        horizontal.start.toDouble(), vertical.start.toDouble(),
        horizontal.endInclusive.toDouble(), vertical.endInclusive.toDouble()
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Crop Photo", fontFamily = FontFamily.Serif) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutfitPhoto(file, emptyList(), region)
                Text("Horizontal Range", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                RangeSlider(
                    value = horizontal,
                    onValueChange = { horizontal = it },
                    modifier = Modifier.semantics { contentDescription = "Horizontal crop" }
                )
                Text("Vertical Range", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                RangeSlider(
                    value = vertical,
                    onValueChange = { vertical = it },
                    modifier = Modifier.semantics { contentDescription = "Vertical crop" }
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onCrop(region) },
                enabled = region.valid() && (horizontal != 0f..1f || vertical != 0f..1f)
            ) { Text("Apply Crop") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun PieceCard(
    piece: ScanPiece,
    number: Int,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
    onMixAndMatch: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        Modifier
                            .size(32.dp)
                            .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("#$number", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    }
                    Column {
                        Text(
                            if (piece.needsConfirmation) "Possible ${piece.name.lowercase()}" else piece.name,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp
                        )
                        Text(
                            piece.type.slot.uppercase(),
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        )
                    }
                }
                if (piece.needsConfirmation) {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.errorContainer) {
                        Text("Needs Review", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                    }
                } else {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                        Text(
                            when (piece.source) {
                                PieceSource.MANUAL -> "Manual"
                                PieceSource.CONFIRMED -> "Verified"
                                PieceSource.MODEL -> piece.score?.let { "${(it * 100).roundToInt()}% Match" } ?: "AI Match"
                            },
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            piece.color?.let {
                Text("Color: $it", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = onEdit) {
                        Icon(Icons.Outlined.Edit, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (piece.needsConfirmation) "Confirm" else "Edit", fontSize = 12.sp)
                    }
                    TextButton(onClick = onRemove) {
                        Icon(Icons.Outlined.DeleteOutline, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Remove", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                    }
                }
                Button(
                    onClick = onMixAndMatch,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Mix & Match", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun PieceEditor(piece: ScanPiece?, onDismiss: () -> Unit, onSave: (GarmentType, String?) -> Unit) {
    val categories = listOf("Tops", "Bottoms", "Dresses", "Outerwear", "Footwear", "Accessories")
    var slot by remember { mutableStateOf(piece?.type?.slot ?: "Tops") }
    var type by remember { mutableStateOf(piece?.type) }
    var color by remember { mutableStateOf(piece?.color) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (piece == null) "Add Clothing Item" else "Review Item Details", fontFamily = FontFamily.Serif) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                EditorMenu("Category", slot, categories) { slot = it; type = null }
                val types = GarmentType.entries.filter { it.slot == slot }
                EditorMenu("Clothing Type", type?.title ?: "Choose type", types.map { it.title }) { name ->
                    type = types.first { it.title == name }
                }
                val unspecified = "Unspecified"
                EditorMenu("Color", color ?: unspecified, listOf(unspecified) + GarmentColors.choices) {
                    color = it.takeIf { c -> c != unspecified }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { type?.let { onSave(it, color) } }, enabled = type != null) {
                Text("Confirm Item")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun EditorMenu(label: String, value: String, options: List<String>, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Box {
            OutlinedButton(
                onClick = { expanded = true },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(value)
                    Icon(Icons.Outlined.ArrowDropDown, null)
                }
            }
            DropdownMenu(expanded, onDismissRequest = { expanded = false }, modifier = Modifier.heightIn(max = 300.dp)) {
                options.forEach { option ->
                    DropdownMenuItem(text = { Text(option) }, onClick = { onSelect(option); expanded = false })
                }
            }
        }
    }
}

@Composable
private fun RecommendationCard(
    entry: RankedGarment,
    onAdd: (ClothingItemEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                FitItemArt(entry.item, Modifier.size(72.dp).clip(RoundedCornerShape(14.dp)))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        entry.item.category.uppercase(),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        letterSpacing = 1.sp
                    )
                    Text(entry.item.name, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Text("${entry.item.color} · ${entry.item.style}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(entry.reason, Modifier.padding(10.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FitPrimaryButton(
                "Mix into Outfit Builder",
                Modifier.fillMaxWidth(),
                onClick = { onAdd(entry.item) }
            )
        }
    }
}

@Composable
private fun ArchivedScan(
    record: ScanRecord,
    state: ScannerState,
    vm: ScannerViewModel,
    back: () -> Unit
) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            FitPageHeader("Saved Analysis", onBack = back)
            Text(record.analysis.aesthetic, style = MaterialTheme.typography.titleLarge, fontFamily = FontFamily.Serif)
            Text(record.analysis.message, fontSize = 13.sp)
            Text(record.analysis.occasions.joinToString(" · "), fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
        }
        items(record.analysis.items) { piece ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(piece.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        listOf(piece.category.catalogSlot, piece.color, piece.pattern, piece.style, piece.silhouette, piece.fit)
                            .filter { it.isNotBlank() && it != "Not assessed" }.joinToString(" · "),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(piece.description, fontSize = 12.sp)
                }
            }
        }
        items(record.analysis.recommendations) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(it.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(it.advice, fontSize = 12.sp)
                }
            }
        }
        state.error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
        item { OutlinedButton(onClick = vm::newScan, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) { Text("Scan Again") } }
    }
}

@Composable
fun ScanHistoryScreen(vm: ScannerViewModel, onBack: () -> Unit, onOpen: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(vm) { vm.refreshLibrary() }
    var deletion by remember { mutableStateOf<String?>(null) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { FitPageHeader("Scan History", onBack = onBack) }
        item {
            Text("Saved outfit analyses on your account. Photos are not retained.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = vm::refreshLibrary) { Text("Refresh") }
        }
        if (state.historyLoading || state.busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        state.historyError?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
        state.error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
        if (!state.historyLoading && state.history.isEmpty()) item { Text("No saved scans yet. Analyze an outfit and tap Save Outfit Analysis.") }

        items(state.history, key = { it.id }) { scan ->
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(scan.analysis.aesthetic.ifBlank { scan.analysis.status.name }, style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Serif)
                    Text(
                        if (scan.createdAtMillis > 0) DateFormat.getDateTimeInstance().format(Date(scan.createdAtMillis)) else "Syncing timestamp…",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text("${scan.analysis.items.size} clothing items detected", fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { vm.openScan(scan); onOpen() }, enabled = !state.busy) { Text("View Analysis") }
                        TextButton(onClick = { deletion = scan.id }, enabled = !state.busy) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
        }
        if (state.history.isNotEmpty()) item {
            TextButton(onClick = { deletion = "ALL" }, enabled = !state.busy) { Text("Delete all scan history", color = MaterialTheme.colorScheme.error) }
        }
    }

    deletion?.let { id ->
        AlertDialog(
            onDismissRequest = { deletion = null },
            title = { Text("Delete scan history?") },
            text = { Text(if (id == "ALL") "All saved scans will be removed from your account." else "This scan will be removed from your account.") },
            confirmButton = { TextButton(onClick = { deletion = null; if (id == "ALL") vm.deleteAllScans() else vm.deleteScan(id) }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deletion = null }) { Text("Cancel") } }
        )
    }
}

@Composable
fun ShoppingFavoritesScreen(vm: ScannerViewModel, onBack: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(vm) { vm.refreshLibrary() }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { FitPageHeader("Saved Outfits", onBack = onBack) }
        item { Text("Your saved outfit searches and recommendations.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (state.favoritesLoading || state.busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        state.favoritesError?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
        state.error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
        if (!state.favoritesLoading && state.favorites.isEmpty()) item { Text("Your saved style finds will appear here.") }

        items(state.favorites, key = { it.id }) { saved ->
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(saved.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(if (saved.savedAtMillis > 0) "Saved ${DateFormat.getDateInstance().format(Date(saved.savedAtMillis))}" else "Syncing saved time…", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { vm.deleteFavorite(saved.id) }, enabled = !state.busy) { Text("Remove", color = MaterialTheme.colorScheme.error) }
                }
            }
        }
    }
}
