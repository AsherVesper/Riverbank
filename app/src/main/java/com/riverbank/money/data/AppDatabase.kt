package com.riverbank.money.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        PoolEntity::class,
        EntryEntity::class,
        LineEntity::class,
        DebtEntity::class,
        AllocationEntity::class,
        PendingEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun poolDao(): PoolDao
    abstract fun entryDao(): EntryDao
    abstract fun debtDao(): DebtDao
    abstract fun pendingDao(): PendingDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "riverbank.db")
                .fallbackToDestructiveMigration()
                .build()
    }
}
