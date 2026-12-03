package com.fitme.app.data.repository

import androidx.room.withTransaction
import com.fitme.app.data.local.FitMeDatabase
import com.fitme.app.data.local.OutfitEntity
import com.fitme.app.data.local.OutfitItemCrossRef
import com.fitme.app.data.local.OutfitPlanEntity
import com.fitme.app.data.local.OutfitWithItems
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class OutfitRepository(
    private val database: FitMeDatabase,
    private val authRepository: SessionProvider
) {
    private val dao = database.outfitDao()
    private val ownerUid = authRepository.state
        .map { (it as? AuthState.Authenticated)?.user?.uid }
        .distinctUntilChanged()

    val outfits: Flow<List<OutfitWithItems>> = ownerUid.flatMapLatest { uid ->
        if (uid == null) flowOf(emptyList()) else dao.observeAll(uid)
    }
    val plans: Flow<List<OutfitPlanEntity>> = ownerUid.flatMapLatest { uid ->
        if (uid == null) flowOf(emptyList()) else dao.observePlans(uid)
    }

    suspend fun find(id: Long): OutfitWithItems? = dao.getById(id, requireUid())

    suspend fun save(
        id: Long?,
        name: String,
        occasion: String,
        itemIds: List<Long>,
        favorite: Boolean? = null
    ): Long {
        require(name.isNotBlank()) { "Enter an outfit name." }
        require(itemIds.isNotEmpty()) { "Select clothing items." }
        val uid = requireUid()
        return database.withTransaction {
            val original = id?.let { dao.getById(it, uid)?.outfit }
            if (id != null && original == null) error("Outfit no longer exists.")
            val outfitId = if (original != null) {
                dao.updateOutfit(original.copy(name = name.trim(), occasion = occasion, isFavorite = favorite ?: original.isFavorite))
                original.id
            } else {
                dao.insertOutfit(
                    OutfitEntity(
                        name = name.trim(),
                        occasion = occasion,
                        ownerUid = uid,
                        isFavorite = favorite ?: false
                    )
                )
            }
            dao.clearItems(outfitId)
            dao.insertItems(itemIds.distinct().map { OutfitItemCrossRef(outfitId, it) })
            outfitId
        }
    }

    suspend fun setFavorite(id: Long, favorite: Boolean) {
        if (dao.setFavorite(id, requireUid(), favorite) == 0) error("Outfit no longer exists.")
    }

    suspend fun delete(id: Long) {
        if (dao.deleteOutfit(id, requireUid()) == 0) error("Outfit no longer exists.")
    }

    suspend fun plan(outfitId: Long, date: String) {
        val uid = requireUid()
        database.withTransaction {
            if (dao.getById(outfitId, uid) == null) error("Outfit no longer exists.")
            dao.deletePlansForDate(date, uid)
            dao.addPlan(OutfitPlanEntity(outfitId = outfitId, plannedDate = date))
        }
    }

    suspend fun removePlan(id: Long) {
        if (dao.deletePlan(id, requireUid()) == 0) error("Planned outfit no longer exists.")
    }

    private fun requireUid(): String = authRepository.currentUserId()
        ?: error("Sign in before accessing saved outfits.")
}
