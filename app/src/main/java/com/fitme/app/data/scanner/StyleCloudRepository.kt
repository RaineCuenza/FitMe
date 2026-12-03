package com.fitme.app.data.scanner

import com.fitme.app.data.repository.FitMeException
import com.fitme.app.data.repository.SessionProvider
import com.fitme.app.domain.scanner.*
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Query
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.encodeToString

/** Every operation captures one authenticated UID. No global private collections or image storage. */
class StyleCloudRepository(private val db: FirebaseFirestore?, private val session: SessionProvider) {
    private fun collection(name: String) = (db ?: throw FitMeException("Firebase is not configured."))
        .collection("users").document(session.currentUserId() ?: throw FitMeException("Sign in again.")).collection(name)

    fun scans() = callbackFlow<List<ScanRecord>> {
        val listener = collection("scans").orderBy("createdAt", Query.Direction.DESCENDING).limit(100).addSnapshotListener { result, error ->
            if (error != null) { close(error); return@addSnapshotListener }
            try {
                trySend(result?.documents.orEmpty().map { document ->
                    val saved = ScanStorageCodec.decode(document.getString("analysisJson") ?: error("Missing analysis"))
                    ScanRecord(document.id, document.getTimestamp("createdAt")?.toDate()?.time ?: 0,
                        document.getString("model").orEmpty(), saved.analysis, saved.shopping)
                })
            } catch (_: Exception) { close(FitMeException("Saved scan data could not be read. Refresh history.")) }
        }
        awaitClose { listener.remove() }
    }
    suspend fun saveScan(record: ScanRecord) = withTimeout(25_000) {
        val prepared = ScanStorageCodec.prepare(record)
        collection("scans").document(record.id).set(mapOf(
            "schemaVersion" to 1, "createdAt" to FieldValue.serverTimestamp(), "model" to record.model,
            "analysisJson" to prepared.json
        )).await()
        prepared.omittedProducts
    }
    suspend fun deleteScan(id: String) = withTimeout(25_000) { collection("scans").document(id).delete().await() }
    suspend fun deleteAllScans() = withTimeout(60_000) {
        val records = collection("scans")
        do {
            val page = records.limit(200).get().await()
            if (page.isEmpty) break
            val batch = db!!.batch(); page.documents.forEach { batch.delete(it.reference) }; batch.commit().await()
        } while (true)
    }
    fun favorites() = callbackFlow<List<SavedProduct>> {
        val listener = collection("favorites").orderBy("savedAt", Query.Direction.DESCENDING).limit(200).addSnapshotListener { result, error ->
            if (error != null) { close(error); return@addSnapshotListener }
            try {
                trySend(result?.documents.orEmpty().map { document ->
                    AnalysisCodec.json.decodeFromString<SavedProduct>(document.getString("recordJson") ?: error("Missing favorite"))
                        .copy(id = document.id, savedAtMillis = document.getTimestamp("savedAt")?.toDate()?.time ?: 0)
                        .also { validateFavorite(it) }
                })
            } catch (_: Exception) { close(FitMeException("Saved product data could not be read. Refresh favorites.")) }
        }
        awaitClose { listener.remove() }
    }
    suspend fun saveFavorite(value: SavedProduct) = withTimeout(25_000) {
        validateFavorite(value)
        val json = AnalysisCodec.json.encodeToString(value)
        require(json.toByteArray(Charsets.UTF_8).size <= 12_000) { "This product is too large to save." }
        collection("favorites").document(value.id).set(mapOf("schemaVersion" to 1,
            "savedAt" to FieldValue.serverTimestamp(), "recordJson" to json)).await()
    }
    private fun validateFavorite(value: SavedProduct) {
        require(value.id.matches(Regex("[A-Za-z0-9_-]{1,128}")) && value.title.isNotBlank() && value.title.length <= 300 && value.source.length <= 160)
        require(value.kind in setOf("SEARCH", "SIMILAR_PRODUCT", "VISUAL_MATCH") && ShoppingSearch.safeWebUrl(value.url))
        value.product?.let { require(ProductValidation.valid(it) && it.url == value.url) }
        require(value.kind == "SEARCH" || ShoppingSearch.safeProductUrl(value.url))
    }
    suspend fun deleteFavorite(id: String) = withTimeout(25_000) { collection("favorites").document(id).delete().await() }
}
