package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [RideScanEntity::class, ExpenseEntity::class], version = 8, exportSchema = false)
abstract class RideScanDatabase : RoomDatabase() {
    abstract fun rideScanDao(): RideScanDao
    abstract fun expenseDao(): ExpenseDao

    companion object {
        @Volatile
        private var INSTANCE: RideScanDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE ride_scans ADD COLUMN originAddress TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE ride_scans ADD COLUMN destinationAddress TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE ride_scans ADD COLUMN passengerRating REAL NOT NULL DEFAULT 0.0")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE ride_scans ADD COLUMN decisionStatusName TEXT NOT NULL DEFAULT 'PENDING'")
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `expenses` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `categoryName` TEXT NOT NULL, `amountBrl` REAL NOT NULL, `note` TEXT NOT NULL, `timestampMillis` INTEGER NOT NULL)"
                )
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE ride_scans ADD COLUMN isFareUncertain INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE ride_scans ADD COLUMN hasIncompleteData INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Conclusão automática de fim de viagem (tela de avaliação /
                // resumo): marca quem concluiu sozinho e se o valor final
                // ficou sem confirmar. Corridas antigas nascem com 0.
                db.execSQL("ALTER TABLE ride_scans ADD COLUMN completedAutomatically INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE ride_scans ADD COLUMN finalFareUnconfirmed INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Botão "Aceitei" (Rodada 6): região do aceite pelo GPS.
                // Corridas antigas nascem sem região ('') e sem coordenadas.
                db.execSQL("ALTER TABLE ride_scans ADD COLUMN regionName TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE ride_scans ADD COLUMN latitude REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE ride_scans ADD COLUMN longitude REAL NOT NULL DEFAULT 0.0")
            }
        }

        fun getInstance(context: Context): RideScanDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    RideScanDatabase::class.java,
                    "rotalucro_scans.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
