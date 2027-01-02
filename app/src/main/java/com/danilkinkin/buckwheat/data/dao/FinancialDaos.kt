package com.danilkinkin.buckwheat.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.danilkinkin.buckwheat.data.entities.AssetEntity
import com.danilkinkin.buckwheat.data.entities.AssetValuationEntity
import com.danilkinkin.buckwheat.data.entities.DebtEntity
import com.danilkinkin.buckwheat.data.entities.SavedTransactionFilter
import kotlinx.coroutines.flow.Flow

@Dao
interface DebtDao {
    @Query("SELECT * FROM debts ORDER BY opened_at DESC, id DESC")
    fun getAll(): Flow<List<DebtEntity>>

    @Query("SELECT * FROM debts ORDER BY opened_at ASC, id ASC")
    suspend fun getAllNow(): List<DebtEntity>

    @Query("SELECT * FROM debts WHERE id = :id")
    suspend fun getById(id: Long): DebtEntity?

    @Insert
    suspend fun insert(debt: DebtEntity): Long

    @Insert
    suspend fun insertAll(debts: List<DebtEntity>)

    @Update
    suspend fun update(debt: DebtEntity)

    @Query("DELETE FROM debts WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE transactions SET debt_id = NULL WHERE debt_id = :debtId")
    suspend fun unlinkTransactions(debtId: Long)

    @Query("UPDATE archived_transactions SET debt_id = NULL WHERE debt_id = :debtId")
    suspend fun unlinkArchivedTransactions(debtId: Long)

    @Query("UPDATE assets SET linked_debt_id = NULL WHERE linked_debt_id = :debtId")
    suspend fun unlinkAssets(debtId: Long)

    @Query("DELETE FROM debts")
    suspend fun deleteAll()
}

@Dao
interface AssetDao {
    @Query("SELECT * FROM assets ORDER BY acquired_at DESC, id DESC")
    fun getAll(): Flow<List<AssetEntity>>

    @Query("SELECT * FROM assets ORDER BY acquired_at ASC, id ASC")
    suspend fun getAllNow(): List<AssetEntity>

    @Query("SELECT * FROM assets WHERE id = :id")
    suspend fun getById(id: Long): AssetEntity?

    @Insert
    suspend fun insert(asset: AssetEntity): Long

    @Insert
    suspend fun insertAll(assets: List<AssetEntity>)

    @Update
    suspend fun update(asset: AssetEntity)

    @Query("DELETE FROM assets WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT * FROM asset_valuations ORDER BY asset_id ASC, date ASC, id ASC")
    fun getValuations(): Flow<List<AssetValuationEntity>>

    @Query("SELECT * FROM asset_valuations ORDER BY asset_id ASC, date ASC, id ASC")
    suspend fun getValuationsNow(): List<AssetValuationEntity>

    @Insert
    suspend fun insertValuation(valuation: AssetValuationEntity): Long

    @Insert
    suspend fun insertValuations(valuations: List<AssetValuationEntity>)

    @Query("DELETE FROM asset_valuations WHERE id = :id")
    suspend fun deleteValuation(id: Long)

    @Query("DELETE FROM asset_valuations WHERE asset_id = :assetId")
    suspend fun deleteValuationsForAsset(assetId: Long)

    @Query("DELETE FROM assets")
    suspend fun deleteAllAssets()

    @Query("DELETE FROM asset_valuations")
    suspend fun deleteAllValuations()
}

@Dao
interface SavedTransactionFilterDao {
    @Query("SELECT * FROM saved_transaction_filters ORDER BY sort_order ASC, id ASC")
    fun getAll(): Flow<List<SavedTransactionFilter>>

    @Query("SELECT * FROM saved_transaction_filters ORDER BY sort_order ASC, id ASC")
    suspend fun getAllNow(): List<SavedTransactionFilter>

    @Insert
    suspend fun insert(filter: SavedTransactionFilter): Long

    @Insert
    suspend fun insertAll(filters: List<SavedTransactionFilter>)

    @Update
    suspend fun update(filter: SavedTransactionFilter)

    @Delete
    suspend fun delete(filter: SavedTransactionFilter)

    @Query("DELETE FROM saved_transaction_filters WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM saved_transaction_filters")
    suspend fun deleteAll()
}
