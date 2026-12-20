package com.danilkinkin.buckwheat.data.dao

import kotlinx.coroutines.flow.Flow
import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.danilkinkin.buckwheat.data.entities.RecurringTemplate

@Dao
interface RecurringDao {
    @Query("SELECT * FROM recurring_templates ORDER BY day_of_month ASC")
    fun getAll(): Flow<List<RecurringTemplate>>

    @Query("SELECT * FROM recurring_templates WHERE enabled = 1 AND state = 'ACTIVE' AND day_of_month = :day")
    suspend fun getDueOnDay(day: Int): List<RecurringTemplate>

    @Query("SELECT * FROM recurring_templates")
    suspend fun getAllNow(): List<RecurringTemplate>

    // Effective subscriptions: not paused by the user and not hidden by the lifecycle.
    @Query(
        "SELECT * FROM recurring_templates " +
            "WHERE enabled = 1 AND state = 'ACTIVE' " +
            "ORDER BY next_payment_date ASC"
    )
    fun getActive(): Flow<List<RecurringTemplate>>

    // Due pipeline input. next_payment_date is nullable for legacy rows, which are
    // derived lazily by the caller before this query runs.
    @Query(
        "SELECT * FROM recurring_templates " +
            "WHERE enabled = 1 AND state = 'ACTIVE' " +
            "AND next_payment_date IS NOT NULL AND next_payment_date <= :date"
    )
    suspend fun getDueOnOrBefore(date: Long): List<RecurringTemplate>

    @Query("SELECT * FROM recurring_templates WHERE mandate_key = :mandateKey LIMIT 1")
    suspend fun findByMandateKey(mandateKey: String): RecurringTemplate?

    @Query("SELECT * FROM recurring_templates WHERE comment = :comment")
    suspend fun findByMerchant(comment: String): List<RecurringTemplate>

    // Records one charged occurrence: the paid date, the advanced next date and the
    // ACTIVE state in one write, so a hidden subscription reappears when it charges.
    @Query(
        "UPDATE recurring_templates SET last_paid_date = :lastPaidDate, " +
            "next_payment_date = :nextPaymentDate, state = 'ACTIVE' WHERE id = :id"
    )
    suspend fun recordPayment(id: Int, lastPaidDate: Long, nextPaymentDate: Long)

    @Query("UPDATE recurring_templates SET state = :state WHERE id = :id")
    suspend fun setState(id: Int, state: String)

    // Moves the next date without touching last_paid_date: used when an occurrence was
    // only queued for confirmation (ASK) or intentionally skipped (OFF).
    @Query("UPDATE recurring_templates SET next_payment_date = :nextPaymentDate WHERE id = :id")
    suspend fun advanceNextPayment(id: Int, nextPaymentDate: Long)

    @Insert
    suspend fun insert(template: RecurringTemplate): Long

    @Insert
    suspend fun insertAll(templates: List<RecurringTemplate>)

    @Update
    suspend fun update(template: RecurringTemplate)

    @Delete
    suspend fun delete(template: RecurringTemplate)

    @Query("DELETE FROM recurring_templates WHERE id = :id")
    suspend fun deleteById(id: Int)

    @Query("DELETE FROM recurring_templates")
    suspend fun deleteAll()
}
