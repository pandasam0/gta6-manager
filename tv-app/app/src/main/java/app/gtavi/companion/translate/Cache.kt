package app.gtavi.companion.translate

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase

@Entity(tableName = "tr") data class TrEntry(@PrimaryKey val en: String, val ar: String, val ts: Long)

@Dao interface TrDao {
    @Query("SELECT ar FROM tr WHERE en = :en LIMIT 1") suspend fun get(en: String): String?
    @Query("INSERT OR REPLACE INTO tr (en, ar, ts) VALUES (:en, :ar, :ts)") suspend fun put(en: String, ar: String, ts: Long)
    @Query("SELECT COUNT(*) FROM tr") suspend fun count(): Int
}

@Database(entities = [TrEntry::class], version = 1, exportSchema = false)
abstract class TrDb : RoomDatabase() {
    abstract fun dao(): TrDao
    companion object {
        fun open(ctx: Context) = Room.databaseBuilder(ctx.applicationContext, TrDb::class.java, "translations.db").build()
    }
}
