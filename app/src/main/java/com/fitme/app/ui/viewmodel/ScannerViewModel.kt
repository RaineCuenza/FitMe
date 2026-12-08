package com.fitme.app.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.fitme.app.FitMeApplication
import com.fitme.app.data.repository.operationMessage
import com.fitme.app.data.scanner.*
import com.fitme.app.domain.recommendation.OutfitAdvice
import com.fitme.app.domain.scanner.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.File
import java.security.MessageDigest
import java.util.UUID

enum class ScanStep { CAMERA, PREVIEW, REVIEW, RESULTS, ARCHIVE }
enum class ScanOutcome { DETECTED, NO_CLOTHING, FAILED }

data class ScannerState(
    val step: ScanStep = ScanStep.CAMERA, val photo: File? = null, val pieces: List<ScanPiece> = emptyList(),
    val outcome: ScanOutcome? = null,
    val warning: String? = null, val busy: Boolean = false, val activity: String = "",
    val error: String? = null, val notice: String? = null, val record: ScanRecord? = null,
    val history: List<ScanRecord> = emptyList(), val favorites: List<SavedProduct> = emptyList(),
    val historyLoading: Boolean = true, val favoritesLoading: Boolean = true,
    val historyError: String? = null, val favoritesError: String? = null, val historySaved: Boolean = false
)

class ScannerViewModel internal constructor(application: Application, private val detector: OutfitDetector) : AndroidViewModel(application) {
    constructor(application: Application) : this(application, FashionDetector(application))
    private val app = application as FitMeApplication
    val images = ImageProcessor(application)
    private val cloud = StyleCloudRepository(app.firebase.firestore, app.authRepository)
    private val mutableState = MutableStateFlow(ScannerState())
    val state = mutableState.asStateFlow()
    private var action: Job? = null
    private var generation = 0L
    private var historyJob: Job? = null
    private var favoritesJob: Job? = null
    private var scanId = UUID.randomUUID().toString()

    private fun perform(label: String, block: suspend () -> Unit) {
        if (state.value.busy) return
        val request = ++generation
        mutableState.update { it.copy(busy = true, activity = label, error = null, notice = null) }
        action = viewModelScope.launch {
            try { block() }
            catch (e: Exception) {
                if (e is CancellationException && e !is TimeoutCancellationException) throw e
                if (request == generation) showError(operationMessage(e))
            } finally {
                if (request == generation) mutableState.update { it.copy(busy = false, activity = "") }
            }
        }
    }

    fun acceptPhoto(uri: Uri, ownedCapture: File? = null) {
        if (state.value.busy) { ownedCapture?.delete(); return }
        perform("Preparing your photo…") {
            try {
                val prepared = images.prepare(uri)
                state.value.photo?.delete()
                scanId = UUID.randomUUID().toString()
                mutableState.update { it.copy(photo = prepared, step = ScanStep.PREVIEW, pieces = emptyList(), outcome = null,
                    warning = null, record = null, historySaved = false) }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                showError(if (e is IllegalArgumentException) e.message ?: "Choose a supported photo." else "This image could not be opened. Choose another photo.")
            } finally { ownedCapture?.delete() }
        }
    }

    fun crop(region: BoundingRegion) {
        val preview = state.value
        val original = preview.photo ?: return
        if (preview.step != ScanStep.PREVIEW) return
        perform("Cropping your photo…") {
            val cropped = images.crop(original, region)
            mutableState.update { it.copy(photo = cropped) }
            original.delete()
        }
    }

    fun analyze() {
        if (state.value.step != ScanStep.PREVIEW) return
        val file = state.value.photo ?: return
        perform("Analyzing your outfit…") {
            try {
                val result = detector.detect(file)
                currentCoroutineContext().ensureActive()
                mutableState.update { it.copy(step = ScanStep.REVIEW, pieces = result.pieces,
                    outcome = if (result.pieces.isEmpty()) ScanOutcome.NO_CLOTHING else ScanOutcome.DETECTED,
                    warning = result.warning, historySaved = false) }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                manualReview("Automatic recognition could not finish. Add clothing manually or retake the photo.")
            } catch (_: LinkageError) {
                manualReview("This device could not load the clothing model. Add clothing manually or retake the photo.")
            } catch (_: OutOfMemoryError) {
                manualReview("There was too little memory to analyze this photo. Add clothing manually or try again after closing other apps.")
            }
        }
    }

    private suspend fun manualReview(message: String) {
        currentCoroutineContext().ensureActive()
        mutableState.update { it.copy(step = ScanStep.REVIEW, pieces = emptyList(), outcome = ScanOutcome.FAILED,
            warning = message, historySaved = false) }
    }
    fun edit(id: String?, type: GarmentType, color: String?) {
        if (state.value.busy || state.value.step != ScanStep.REVIEW || (color != null && color !in GarmentColors.choices)) return
        mutableState.update { current ->
            val pieces = if (id == null && current.pieces.size < 20) {
                current.pieces + ScanPiece(UUID.randomUUID().toString(), type, color)
            } else current.pieces.map { piece ->
                if (piece.id != id) piece else piece.copy(type = type, color = color,
                    score = if (type == piece.type) piece.score else null,
                    source = if (piece.source == PieceSource.MANUAL) PieceSource.MANUAL else PieceSource.CONFIRMED,
                    needsConfirmation = false)
            }
            current.copy(pieces = pieces, historySaved = false, notice = null)
        }
    }
    fun remove(id: String) {
        if (state.value.busy || state.value.step != ScanStep.REVIEW) return
        mutableState.update { it.copy(pieces = it.pieces.filterNot { p -> p.id == id }, historySaved = false) }
    }
    fun review() {
        if (!state.value.busy && state.value.step == ScanStep.RESULTS)
            mutableState.update { it.copy(step = ScanStep.REVIEW, notice = null) }
    }
    fun finishReview() {
        if (!state.value.busy && state.value.step == ScanStep.REVIEW && state.value.pieces.isNotEmpty() && state.value.pieces.none { it.needsConfirmation })
            mutableState.update { it.copy(step = ScanStep.RESULTS, error = null) }
    }

    fun saveScan(advice: OutfitAdvice, occasion: String) {
        val current = state.value
        if (current.step != ScanStep.RESULTS || current.historySaved || current.pieces.any { it.needsConfirmation }) return
        val items = current.pieces.map {
            DetectedClothingItem(it.id, it.name, it.type.category, it.color ?: "Unspecified", "Not assessed", "Not assessed",
                "Not assessed", "Reviewed clothing item", searchKeywords = listOf(it.searchTerms), region = it.region)
        }
        val analysis = OutfitAnalysis(AnalysisStatus.OK, advice.assessment.take(600), "Reviewed outfit",
            listOf(occasion).filter(String::isNotBlank), emptyList(), items,
            advice.complementary.take(12).map { StylingRecommendation(it.item.name, it.reason, emptyList()) })
        val record = ScanRecord(scanId, System.currentTimeMillis(), "YOLOS Fashionpedia 512", analysis)
        perform("Saving the text analysis…") {
            cloud.saveScan(record)
            mutableState.update { it.copy(historySaved = true, notice = "Outfit analysis saved to your account.") }
        }
    }

    fun favoriteSearch(title: String, url: String) = perform("Saving shopping search…") {
        cloud.saveFavorite(SavedProduct(hash(url), title, url, "SEARCH", "Shopee Philippines", System.currentTimeMillis()))
        mutableState.update { it.copy(notice = "Search saved to shopping favorites.") }
    }
    fun toggleFavorite(product: SimilarProduct) {
        val saved = state.value.favorites.firstOrNull { it.url == product.url }
        if (saved != null) deleteFavorite(saved.id) else perform("Saving shopping favorite…") {
            cloud.saveFavorite(SavedProduct(hash(product.url), product.title, product.url,
                if (product.destinationKind == "VISUAL_MATCH") "VISUAL_MATCH" else "SIMILAR_PRODUCT",
                product.source.orEmpty(), System.currentTimeMillis(), product))
        }
    }
    fun deleteFavorite(id: String) = perform("Removing favorite…") { cloud.deleteFavorite(id) }
    fun deleteScan(id: String) = perform("Deleting scan…") {
        cloud.deleteScan(id)
        if (state.value.record?.id == id) mutableState.update { it.copy(record = null, step = ScanStep.CAMERA) }
    }
    fun deleteAllScans() = perform("Deleting history…") {
        cloud.deleteAllScans()
        mutableState.update { it.copy(record = null, historySaved = false, step = if (it.step == ScanStep.ARCHIVE) ScanStep.CAMERA else it.step) }
    }
    fun openScan(scan: ScanRecord) {
        if (state.value.busy) return
        newScan()
        mutableState.update { it.copy(record = scan, step = ScanStep.ARCHIVE, historySaved = true) }
    }
    fun cancel() {
        generation++
        action?.cancel()
        mutableState.update { it.copy(busy = false, activity = "", notice = null) }
    }
    fun newScan() {
        cancel()
        state.value.photo?.delete()
        scanId = UUID.randomUUID().toString()
        mutableState.update { it.copy(photo = null, step = ScanStep.CAMERA, pieces = emptyList(), outcome = null, warning = null,
            record = null, historySaved = false, error = null, notice = null) }
    }
    fun showError(message: String) { mutableState.update { it.copy(error = message) } }
    fun refreshLibrary() {
        historyJob?.cancel(); favoritesJob?.cancel()
        mutableState.update { it.copy(historyLoading = true, favoritesLoading = true, historyError = null, favoritesError = null) }
        historyJob = viewModelScope.launch {
            cloud.scans().catch { e -> mutableState.update { it.copy(historyLoading = false, historyError = operationMessage(e as? Exception ?: Exception())) } }
                .collect { records -> mutableState.update { it.copy(history = records, historyLoading = false) } }
        }
        favoritesJob = viewModelScope.launch {
            cloud.favorites().catch { e -> mutableState.update { it.copy(favoritesLoading = false, favoritesError = operationMessage(e as? Exception ?: Exception())) } }
                .collect { records -> mutableState.update { it.copy(favorites = records, favoritesLoading = false) } }
        }
    }
    override fun onCleared() { action?.cancel(); state.value.photo?.delete() }
    private fun hash(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }
}
