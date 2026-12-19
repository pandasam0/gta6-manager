package app.gtavi.companion

import app.gtavi.companion.update.UpdateInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateInfoTest {
    private val sha = "a".repeat(64)
    private fun json(code: Any = 51, name: String = "0.1.51", url: String = UpdateInfo.APK_URL, s: String = sha, size: Any = 69586676) =
        """{"versionCode":$code,"versionName":"$name","url":"$url","sha256":"$s","size":$size}"""

    @Test fun parsesWhatCiWrites() {
        val i = UpdateInfo.parse(json())!!
        assertEquals(51, i.versionCode); assertEquals("0.1.51", i.versionName); assertEquals(69586676L, i.size)
        assertTrue(i.isNewerThan(50)); assertFalse(i.isNewerThan(51)); assertFalse(i.isNewerThan(60))
    }

    @Test fun onlyTheAppsOwnLinkIsAccepted() {
        assertNull(UpdateInfo.parse(json(url = "https://evil.example/leonida.apk")))
        assertNull(UpdateInfo.parse(json(url = "http://leonida-apk.vercel.app/leonida.apk")))
        assertNull(UpdateInfo.parse(json(url = "https://leonida-apk.vercel.app/other.apk")))
        assertNotNull(UpdateInfo.parse("""{"versionCode":2,"versionName":"0.1.2","sha256":"$sha","size":10}"""))  // url defaults to the app's own
    }

    @Test fun refusesBadFields() {
        assertNull(UpdateInfo.parse(json(s = "xyz")))
        assertNull(UpdateInfo.parse(json(s = "A".repeat(63))))
        assertNull(UpdateInfo.parse(json(size = 0)))
        assertNull(UpdateInfo.parse(json(size = UpdateInfo.MAX_SIZE + 1)))
        assertNull(UpdateInfo.parse(json(code = 0)))
        assertNull(UpdateInfo.parse(json(name = "<script>")))
        assertNull(UpdateInfo.parse("not json"))
        assertNull(UpdateInfo.parse("{}"))
    }

    @Test fun uppercaseChecksumIsNormalised() {
        assertEquals(sha, UpdateInfo.parse(json(s = "A".repeat(64)))!!.sha256)
    }
}
