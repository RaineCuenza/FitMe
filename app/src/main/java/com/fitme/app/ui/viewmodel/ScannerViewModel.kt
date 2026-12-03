package com.fitme.app.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.fitme.app.BuildConfig
import com.fitme.app.FitMeApplication
import com.fitme.app.data.repository.operationMessage
import com.fitme.app.data.scanner.*
import com.fitme.app.domain.scanner.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.security.MessageDigest
import java.util.UUID

data class ItemShoppingState(val loading: Boolean = false, val error: String? = null, val notice: String? = null)
data class ScannerState(
    val photo: File? = null, val busy: Boolean = false, val activity: String = "",
    val error: String? = null, val notice: String? = null, val record: ScanRecord? = null,
    val shoppingStatus: Map<String, ItemShoppingState> = emptyMap(),
    val history: List<ScanRecord> = emptyList(), val favorites: List<SavedProduct> = emptyList(),
    val historyLoading: Boolean = true, val favoritesLoading: Boolean = true,
    val historyError: String? = null, val favoritesError: String? = null,
    val historySaved: Boolean = false
)
class ScannerViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as FitMeApplication
    val images = ImageProcessor(application)
    private val ai = AiStyleRepository(app.firebase.app)
    private val cloud = StyleCloudRepository(app.firebase.firestore, app.authRepository)
    private val shopping = VisualShoppingRepository(app.firebase)
    val visualSearchConfigured get() = shopping.configured
    private val mutableState = MutableStateFlow(ScannerState())
    val state = mutableState.asStateFlow()
    private var action: Job? = null
    private var generation = 0L
    private var historyJob: Job? = null
    private var favoritesJob: Job? = null
    private val shoppingJobs = mutableMapOf<String, Job>()
    private val shoppingSlots = Semaphore(2)
    private var shoppingEpoch = 0L
    init { images.clear(); refreshLibrary() }
    private fun perform(label: String, block: suspend () -> Unit) {
        if (mutableState.value.busy) return
        mutableState.update { it.copy(busy = true, activity = label, error = null, notice = null) }
        val request = ++generation
        action = viewModelScope.launch {
            try { block() }
            catch (e: Exception) {
                if (e is CancellationException && e !is TimeoutCancellationException) throw e
                if (request == generation) mutableState.update { it.copy(error = operationMessage(e)) }
            } finally { if (request == generation) mutableState.update { it.copy(busy = false, activity = "") } }
        }
    }
    fun acceptPhoto(uri: Uri, ownedCapture: File? = null) = perform("Preparing your photo") {
        try {
            val clean = images.prepare(uri)
            cancelShopping()
            mutableState.value.photo?.delete()
            mutableState.update { it.copy(photo = clean, record = null, shoppingStatus = emptyMap(), historySaved = false) }
        } finally { ownedCapture?.delete() }
    }
    fun crop(region: BoundingRegion) = perform("Cropping your photo") {
        val old = mutableState.value.photo ?: return@perform
        val result = images.crop(old, region)
        mutableState.update { it.copy(photo = result) }; old.delete()
    }
    fun analyze(consented: Boolean) {
        if (!consented) return
        val photo = mutableState.value.photo ?: return
        perform("Verifying secure AI access") {
            val preferences = app.settingsRepository.preferences.first { it.isLoaded }
            val result = ai.analyze(photo, preferences.styles) {
                mutableState.update { it.copy(activity = "Analyzing colors, pieces and styling") }
            }
            cancelShopping()
            mutableState.update { it.copy(record = ScanRecord(UUID.randomUUID().toString(), System.currentTimeMillis(), BuildConfig.GEMINI_MODEL, result), shoppingStatus = emptyMap(), historySaved = false) }
            // Bound automatic searches. Further items are searched only when requested.
            if (shopping.configured) result.items.take(3).forEach { searchProducts(it) }
        }
    }
    fun saveScan() {
        val record = mutableState.value.record ?: return
        if (mutableState.value.historySaved) return
        perform("Saving scan details") {
            val omitted = cloud.saveScan(record)
            mutableState.update { it.copy(historySaved = it.record == record, notice =
                if (omitted > 0) "Analysis and a selection of products saved to fit history limits. Save other products to favorites."
                else "Analysis and current shopping results saved. Your photo is not stored in history.") }
        }
    }
    fun searchProducts(item: DetectedClothingItem, refresh: Boolean = false) {
        val record = mutableState.value.record ?: return
        if (record.analysis.items.none { it.id == item.id } || shoppingJobs[item.id]?.isActive == true ||
            !refresh && record.shopping.any { it.itemId == item.id }) return
        val epoch = shoppingEpoch
        mutableState.update { it.copy(shoppingStatus = it.shoppingStatus + (item.id to ItemShoppingState(loading = true))) }
        shoppingJobs[item.id] = viewModelScope.launch {
            try {
                val result = shoppingSlots.withPermit { shopping.search(item) }
                if (epoch == shoppingEpoch && mutableState.value.record?.id == record.id) {
                    val snapshot = ItemShoppingSnapshot(item.id, ShoppingSearch.query(item), result.products, result.provider, result.fetchedAtMillis)
                    mutableState.update { state -> state.copy(
                        record = state.record?.copy(shopping = state.record.shopping.filterNot { it.itemId == item.id } + snapshot),
                        shoppingStatus = state.shoppingStatus + (item.id to ItemShoppingState(notice = result.notice)), historySaved = false)
                    }
                }
            } catch (error: Exception) {
                if (error is CancellationException && error !is TimeoutCancellationException) throw error
                if (epoch == shoppingEpoch) mutableState.update { it.copy(shoppingStatus = it.shoppingStatus +
                    (item.id to ItemShoppingState(error = operationMessage(error)))) }
            }
        }
    }
    private fun cancelShopping() {
        shoppingEpoch++; shoppingJobs.values.forEach { it.cancel() }; shoppingJobs.clear()
    }
    fun visualSearch(item: DetectedClothingItem, region: BoundingRegion, consented: Boolean) {
        if (!consented) return
        val photo = mutableState.value.photo ?: return
        perform("Finding visually similar products") {
            shoppingJobs.remove(item.id)?.cancel()
            mutableState.update { it.copy(shoppingStatus = it.shoppingStatus - item.id) }
            val crop = images.crop(photo, region, forSearch = true)
            try {
                val products = shopping.search(crop)
                mutableState.update { it.copy(record = it.record?.copy(shopping = it.record.shopping.filterNot { saved -> saved.itemId == item.id } +
                    ItemShoppingSnapshot(item.id, ShoppingSearch.query(item), products, "SerpApi / Google Lens", System.currentTimeMillis())),
                    shoppingStatus = it.shoppingStatus - item.id, historySaved = false) }
            }
            finally { crop.delete() }
        }
    }
    fun favorite(search: MarketplaceSearch, item: DetectedClothingItem) = saveFavorite(
        SavedProduct(hash(search.url), item.name, search.url, "SEARCH", search.marketplace, System.currentTimeMillis()))
    fun favorite(product: SimilarProduct) = saveFavorite(
        SavedProduct(hash(product.url), product.title, product.url, if (product.destinationKind == "VISUAL_MATCH") "VISUAL_MATCH" else "SIMILAR_PRODUCT", product.source.orEmpty(), System.currentTimeMillis(), product))
    fun toggleFavorite(product: SimilarProduct) {
        val saved = mutableState.value.favorites.firstOrNull { it.url == product.url }
        if (saved == null) favorite(product) else deleteFavorite(saved.id)
    }
    private fun saveFavorite(value: SavedProduct) = perform("Saving favorite") {
        cloud.saveFavorite(value); mutableState.update { it.copy(notice = "Saved to shopping favorites.") }
    }
    fun deleteFavorite(id: String) = perform("Removing favorite") { cloud.deleteFavorite(id) }
    fun deleteScan(id: String) = perform("Deleting scan") { cloud.deleteScan(id); if (mutableState.value.record?.id == id) { cancelShopping(); mutableState.update { it.copy(record = null, shoppingStatus = emptyMap(), historySaved = false) } } }
    fun deleteAllScans() = perform("Deleting scan history") { cloud.deleteAllScans(); cancelShopping(); mutableState.update { it.copy(record = null, shoppingStatus = emptyMap(), historySaved = false) }; images.clear(); mutableState.update { it.copy(photo = null) } }
    fun openScan(scan: ScanRecord) {
        if (mutableState.value.busy) return
        cancelShopping()
        images.clear()
        mutableState.update { it.copy(photo = null, record = scan, historySaved = true, shoppingStatus = emptyMap(), error = null, notice = null) }
    }
    fun newScan() {
        generation++; action?.cancel(); cancelShopping(); images.clear()
        mutableState.update { it.copy(photo = null, record = null, shoppingStatus = emptyMap(), error = null, notice = null, busy = false, historySaved = false) }
    }
    fun cancel() { generation++; action?.cancel(); cancelShopping(); mutableState.update { it.copy(busy = false, shoppingStatus = emptyMap(), notice = "Request cancelled. A request already sent may still count toward the provider's quota.") } }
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
    override fun onCleared() { generation++; action?.cancel(); cancelShopping(); images.clear() }
    private fun hash(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }
}
