package com.riverbank.money.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update

@Dao
interface PoolDao {
    @Query("SELECT * FROM pools ORDER BY sort ASC, id ASC")
    suspend fun all(): List<PoolEntity>

    @Query("SELECT * FROM pools WHERE kind = :kind LIMIT 1")
    suspend fun byKind(kind: String): PoolEntity?

    @Query("SELECT COALESCE(MAX(sort), 0) FROM pools")
    suspend fun maxSort(): Int

    @Insert
    suspend fun insert(pool: PoolEntity): Long

    @Update
    suspend fun update(pool: PoolEntity)

    @Query("DELETE FROM pools WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface EntryDao {
    @Insert
    suspend fun insert(entry: EntryEntity): Long

    @Insert
    suspend fun insertLines(lines: List<LineEntity>)

    @Update
    suspend fun update(entry: EntryEntity)

    @Query("SELECT * FROM entries")
    suspend fun all(): List<EntryEntity>

    @Query("SELECT * FROM lines")
    suspend fun allLines(): List<LineEntity>

    @Query("SELECT * FROM entries WHERE id = :id")
    suspend fun byId(id: Long): EntryEntity?

    @Query("SELECT * FROM lines WHERE entryId = :id")
    suspend fun linesOf(id: Long): List<LineEntity>

    @Query("DELETE FROM lines WHERE entryId = :id")
    suspend fun deleteLinesOf(id: Long)

    @Query("DELETE FROM entries WHERE id = :id")
    suspend fun delete(id: Long)

    @Transaction
    suspend fun create(entry: EntryEntity, lines: List<LineEntity>): Long {
        val id = insert(entry)
        insertLines(lines.map { it.copy(entryId = id) })
        return id
    }
}

@Dao
interface DebtDao {
    @Query("SELECT * FROM debts")
    suspend fun all(): List<DebtEntity>

    @Insert
    suspend fun insert(debt: DebtEntity): Long

    @Update
    suspend fun update(debt: DebtEntity)

    @Query("DELETE FROM debts WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM allocations")
    suspend fun allAllocations(): List<AllocationEntity>

    @Insert
    suspend fun insertAllocations(rows: List<AllocationEntity>)
}

@Dao
interface PendingDao {
    @Query("SELECT * FROM pendings")
    suspend fun all(): List<PendingEntity>

    @Insert
    suspend fun insert(item: PendingEntity): Long

    @Update
    suspend fun update(item: PendingEntity)

    @Query("DELETE FROM pendings WHERE id = :id")
    suspend fun delete(id: Long)
}
