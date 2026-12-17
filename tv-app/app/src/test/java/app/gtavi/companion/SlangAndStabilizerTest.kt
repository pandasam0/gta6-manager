package app.gtavi.companion

import app.gtavi.companion.translate.Glossary
import app.gtavi.companion.translate.Phrasebook
import app.gtavi.companion.translate.SlangExplainer
import app.gtavi.companion.translate.SubtitleStabilizer
import app.gtavi.companion.translate.SubtitleStabilizer.Action
import app.gtavi.companion.translate.TrCache
import app.gtavi.companion.translate.TranslationCore
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SlangAndStabilizerTest {
    private val slang = SlangExplainer(listOf("ride or die\tloyal partner\tشريك وفيّ", "gonna\tgoing to\t", "ain't\tis not\t"))

    @Test fun slangRewrittenAndNoted() {
        val r = slang.normalize("She is my ride or die, I'm gonna help")
        assertEquals("She is my loyal partner, I'm going to help", r.plain); assertEquals(1, r.notes.size)
    }
    @Test fun slangWithoutNoteAddsNothing() = assertEquals(0, slang.normalize("It ain't me").notes.size)

    private class Mem : TrCache { val m = HashMap<String, String>(); override suspend fun get(key: String) = m[key]; override suspend fun put(key: String, ar: String) { m[key] = ar } }
    private fun core(on: Boolean, cache: Mem, seen: MutableList<String>) = TranslationCore(Glossary(emptyList()), Phrasebook(emptyList()), cache,
        engine = { t -> seen.add(t); "AR($t)" }, slang = slang, slangOn = { on }, clock = { 0L })

    @Test fun slangOffByDefaultSendsOriginal() = runTest {
        val seen = ArrayList<String>(); core(false, Mem(), seen).translate("She is my ride or die"); assertEquals("She is my ride or die", seen[0])
    }
    @Test fun slangOnSendsPlainAndAppendsNote() = runTest {
        val seen = ArrayList<String>(); val r = core(true, Mem(), seen).translate("She is my ride or die")!!
        assertEquals("She is my loyal partner", seen[0]); assertTrue(r.ar.contains("شريك وفيّ"))
    }
    @Test fun slangAndPlainUseSeparateCacheKeys() = runTest {
        val c = Mem(); val seen = ArrayList<String>()
        core(false, c, seen).translate("She is my ride or die"); core(true, c, seen).translate("She is my ride or die")
        assertEquals(2, seen.size); assertEquals(2, c.m.size)
    }

    @Test fun showThenKeepOnNearDuplicate() {
        val s = SubtitleStabilizer(); assertEquals(Action.SHOW, s.onText("Get in the car now", 0)); assertEquals(Action.KEEP, s.onText("Get in the car n0w", 300))
    }
    @Test fun differentLineShows() {
        val s = SubtitleStabilizer(); s.onText("Get in the car", 0); assertEquals(Action.SHOW, s.onText("Where are we going", 2000))
    }
    @Test fun clearsAfterBlankAndMinShow() {
        val s = SubtitleStabilizer(1200, 1500); s.onText("Hello there friend", 0)
        assertEquals(Action.KEEP, s.onText("", 500)); assertEquals(Action.KEEP, s.tick(1200)); assertEquals(Action.CLEAR, s.tick(2000))
    }
    @Test fun blankWithoutShownNeverClears() { val s = SubtitleStabilizer(); s.onText("", 0); assertEquals(Action.KEEP, s.tick(10_000)) }
    @Test fun reappearingTextCancelsClear() {
        val s = SubtitleStabilizer(1200, 1500); s.onText("Hello there friend", 0); s.onText("", 1000); s.onText("Hello there friend", 1500)
        assertEquals(Action.KEEP, s.tick(5000))
    }
    @Test fun menuLikeTextNotShown() {
        val s = SubtitleStabilizer(); assertEquals(Action.KEEP, s.onText("Settings\nMap\nBrief\nOnline\nStats", 0))
    }
    @Test fun menuDetection() {
        assertTrue(SubtitleStabilizer.looksLikeMenu("Resume\nOptions\nQuit")); assertFalse(SubtitleStabilizer.looksLikeMenu("I told you we should have taken the other road.")); 
        assertFalse(SubtitleStabilizer.looksLikeMenu("Back off, Jason. I mean it."))
    }
    @Test fun similarityBounds() { assertEquals(1.0, SubtitleStabilizer.similarity("a", "a"), 0.0); assertTrue(SubtitleStabilizer.similarity("abc", "xyz") < 0.1) }
}
