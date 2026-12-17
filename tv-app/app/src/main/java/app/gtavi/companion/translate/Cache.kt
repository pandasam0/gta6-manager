package app.gtavi.companion.translate

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Entity(tableName = "tr") data class TrEntry(@PrimaryKey val en: String, val ar: String, val ts: Long)

/** A line the player corrected. [machineAr] is what the app showed before; [uploaded] = sent to the shared list. */
@Entity(tableName = "fix") data class FixEntry(@PrimaryKey val en: String, val ar: String, val machineAr: String, val ts: Long, val uploaded: Boolean)

@Dao interface TrDao {
    @Query("SELECT ar FROM tr WHERE en = :en LIMIT 1") suspend fun get(en: String): String?
    @Query("INSERT OR REPLACE INTO tr (en, ar, ts) VALUES (:en, :ar, :ts)") suspend fun put(en: String, ar: String, ts: Long)
    @Query("SELECT COUNT(*) FROM tr") suspend fun count(): Int
    @Query("DELETE FROM tr WHERE ar LIKE '(نموذج الترجمة غير محمّل%'") suspend fun dropModelHints(): Int
    /** Newest machine translations (slang-mode entries start with "s:" and are left out). */
    @Query("SELECT * FROM tr WHERE en NOT LIKE 's:%' ORDER BY ts DESC LIMIT :n") suspend fun recent(n: Int): List<TrEntry>

    @Query("INSERT OR REPLACE INTO fix (en, ar, machineAr, ts, uploaded) VALUES (:en, :ar, :machineAr, :ts, 0)")
    suspend fun putFix(en: String, ar: String, machineAr: String, ts: Long)
    @Query("SELECT * FROM fix ORDER BY ts") suspend fun fixes(): List<FixEntry>
    @Query("SELECT * FROM fix WHERE uploaded = 0 ORDER BY ts LIMIT :n") suspend fun pendingFixes(n: Int): List<FixEntry>
    @Query("UPDATE fix SET uploaded = 1 WHERE en = :en AND ts = :ts") suspend fun markUploaded(en: String, ts: Long)
}

@Database(entities = [TrEntry::class, FixEntry::class], version = 2, exportSchema = false)
abstract class TrDb : RoomDatabase() {
    abstract fun dao(): TrDao
    companion object {
        /** v1 -> v2: adds the corrections table; the translation cache is kept. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `fix` (`en` TEXT NOT NULL, `ar` TEXT NOT NULL, `machineAr` TEXT NOT NULL, `ts` INTEGER NOT NULL, `uploaded` INTEGER NOT NULL, PRIMARY KEY(`en`))")
            }
        }
        fun open(ctx: Context) = Room.databaseBuilder(ctx.applicationContext, TrDb::class.java, "translations.db").addMigrations(MIGRATION_1_2).build()
    }
}
