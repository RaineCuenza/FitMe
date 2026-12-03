package com.fitme.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface OutfitDao {
    @Transaction
    @Query("SELECT * FROM outfits WHERE ownerUid = :ownerUid ORDER BY createdAt DESC, id DESC")
    fun observeAll(ownerUid: String): Flow<List<OutfitWithItems>>

    @Transaction
    @Query("SELECT * FROM outfits WHERE id = :id AND ownerUid = :ownerUid LIMIT 1")
    suspend fun getById(id: Long, ownerUid: String): OutfitWithItems?

    @Insert
    suspend fun insertOutfit(outfit: OutfitEntity): Long

    @Update
    suspend fun updateOutfit(outfit: OutfitEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItems(items: List<OutfitItemCrossRef>)

    @Query("DELETE FROM outfit_items WHERE outfitId = :id")
    suspend fun clearItems(id: Long)

    @Query("UPDATE outfits SET isFavorite = :favorite WHERE id = :id AND ownerUid = :ownerUid")
    suspend fun setFavorite(id: Long, ownerUid: String, favorite: Boolean): Int

    @Query("DELETE FROM outfits WHERE id = :id AND ownerUid = :ownerUid")
    suspend fun deleteOutfit(id: Long, ownerUid: String): Int

    @Query(
        "SELECT outfit_plans.* FROM outfit_plans " +
            "INNER JOIN outfits ON outfits.id = outfit_plans.outfitId " +
            "WHERE outfits.ownerUid = :ownerUid " +
            "ORDER BY plannedDate ASC, outfit_plans.id DESC"
    )
    fun observePlans(ownerUid: String): Flow<List<OutfitPlanEntity>>

    @Query(
        "DELETE FROM outfit_plans WHERE plannedDate = :date " +
            "AND outfitId IN (SELECT id FROM outfits WHERE ownerUid = :ownerUid)"
    )
    suspend fun deletePlansForDate(date: String, ownerUid: String)

    @Insert
    suspend fun addPlan(plan: OutfitPlanEntity): Long

    @Query(
        "DELETE FROM outfit_plans WHERE id = :planId " +
            "AND outfitId IN (SELECT id FROM outfits WHERE ownerUid = :ownerUid)"
    )
    suspend fun deletePlan(planId: Long, ownerUid: String): Int
}
