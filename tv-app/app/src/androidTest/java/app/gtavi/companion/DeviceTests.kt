package app.gtavi.companion

import android.graphics.Bitmap
import android.graphics.Color
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.gtavi.companion.data.Regions
import app.gtavi.companion.data.Store
import app.gtavi.companion.ocr.RegionWatcher
import app.gtavi.companion.translate.TrDb
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Runs on an emulator (CI). Not a real TV, not a PS5. */
@RunWith(AndroidJUnit4::class)
class DeviceTests {
    private val ctx get() = ApplicationProvider.getApplicationContext<android.content.Context>()
    private fun solid(c: Int) = Bitmap.createBitmap(200, 40, Bitmap.Config.ARGB_8888).also { it.eraseColor(c) }

    @Test fun roomCacheRoundTrip() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ctx, TrDb::class.java).build()
        assertNull(db.dao().get("hello")); db.dao().put("hello", "مرحبا", 1); assertEquals("مرحبا", db.dao().get("hello"))
        db.dao().put("hello", "أهلا", 2); assertEquals("أهلا", db.dao().get("hello")); assertEquals(1, db.dao().count()); db.close()
    }
    @Test fun watcherIgnoresStaticFrames() {
        val w = RegionWatcher(); val results = (1..6).map { w.update(solid(Color.BLACK), it * 110L) }
        assertFalse(results.drop(1).any { it == RegionWatcher.Verdict.CHANGING })
    }
    @Test fun watcherReadsOnlyAfterTwoStableFrames() {
        val w = RegionWatcher(); w.update(solid(Color.BLACK), 0); w.update(solid(Color.BLACK), 110); w.update(solid(Color.BLACK), 220)
        assertEquals(RegionWatcher.Verdict.CHANGING, w.update(solid(Color.WHITE), 330))     // appears
        val next = w.update(solid(Color.WHITE), 440)                                          // stable once
        assertTrue(next == RegionWatcher.Verdict.READY)
        assertEquals(RegionWatcher.Verdict.IDLE, w.update(solid(Color.WHITE), 550))          // same content: no second read
    }
    @Test fun watcherDoesNotReadWhileFading() {
        val w = RegionWatcher(); w.update(solid(Color.BLACK), 0)
        var ready = 0; var t = 110L
        for (g in listOf(40, 80, 120)) { if (w.update(solid(Color.rgb(g, g, g)), t) != RegionWatcher.Verdict.CHANGING) ready++; t += 110 }
        assertEquals(0, ready)
    }
    @Test fun storeRegionToggleDefaults() {
        val s = Store(ctx); ctx.getSharedPreferences("settings", 0).edit().clear().commit()
        assertTrue(s.translateRegion(Regions.SUBTITLE)); assertFalse(s.translateRegion(Regions.MISSION)); assertFalse(s.translateRegion(Regions.ALERTS)); assertFalse(s.translateRegion(Regions.MONEY))
        s.setTranslateRegion(Regions.MISSION, true); assertTrue(s.translateRegion(Regions.MISSION))
        s.setTranslateRegion(Regions.MONEY, true); assertFalse(s.translateRegion(Regions.MONEY))
        s.setTranslateRegion(Regions.SUBTITLE, false); assertFalse(s.translateRegion(Regions.SUBTITLE))
    }
    @Test fun storeEncryptedTokenRoundTrip() {
        val s = Store(ctx); s.trackerToken = "abc"; assertEquals("abc", s.trackerToken); s.trackerToken = null; assertNull(s.trackerToken)
    }
    @Test fun regionGeometryStoredAndLoaded() {
        val s = Store(ctx); val r = Regions.defaults().first(); r.l = 0.11f; r.save(s.plain)
        assertEquals(0.11f, Regions.load(s.plain).first { it.id == r.id }.l, 0.0001f)
    }
    @Test fun roomMigratesV1CacheAndKeepsIt() = runBlocking<Unit> {
        val name = "mig-test.db"; ctx.deleteDatabase(name)
        val f = ctx.getDatabasePath(name).also { it.parentFile?.mkdirs() }
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(f, null).use { d ->
            d.execSQL("CREATE TABLE IF NOT EXISTS `tr` (`en` TEXT NOT NULL, `ar` TEXT NOT NULL, `ts` INTEGER NOT NULL, PRIMARY KEY(`en`))")
            d.execSQL("INSERT INTO tr VALUES ('hello', 'مرحبا', 1)")
            d.version = 1
        }
        val db = Room.databaseBuilder(ctx, TrDb::class.java, name).addMigrations(TrDb.MIGRATION_1_2).build()
        assertEquals("مرحبا", db.dao().get("hello"))
        db.dao().putFix("get in", "اركب", "ادخل", 5)
        assertEquals(1, db.dao().pendingFixes(10).size)
        db.dao().markUploaded("get in", 5)
        assertEquals(0, db.dao().pendingFixes(10).size); assertEquals("اركب", db.dao().fixes().single().ar)
        db.close(); ctx.deleteDatabase(name)
    }
    @Test fun recentSkipsSlangEntries() = runBlocking<Unit> {
        val db = Room.inMemoryDatabaseBuilder(ctx, TrDb::class.java).build()
        db.dao().put("a b", "أ", 1); db.dao().put("s:a b", "أ*", 2)
        assertEquals(listOf("a b"), db.dao().recent(10).map { it.en }); db.close()
    }
    @Test fun newRegionsStartOff() {
        val s = Store(ctx); ctx.getSharedPreferences("settings", 0).edit().clear().commit()
        for (id in listOf(Regions.PHONE, Regions.MENU, Regions.MAP)) assertFalse(s.translateRegion(id))
        assertTrue(Regions.defaults().filter { !it.alwaysRead }.map { it.id }.containsAll(listOf(Regions.PHONE, Regions.MENU, Regions.MAP)))
        assertFalse(s.explainSlang); assertTrue(s.restartFrozenStream); assertFalse(s.subtitleOverLine)
    }
    @Test fun subtitleStyleRoundTrip() {
        val s = Store(ctx); ctx.getSharedPreferences("settings", 0).edit().clear().commit()
        assertEquals(app.gtavi.companion.overlay.SubtitleStyle(), s.subtitleStyle)
        val st = app.gtavi.companion.overlay.SubtitleStyle(size = 3, color = 1, background = 0, font = 2, width = 2, height = 0)
        s.subtitleStyle = st; assertEquals(st, s.subtitleStyle)
    }
}
