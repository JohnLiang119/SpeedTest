package com.johnliang119.speedtest.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReleaseAssetsTest {

    @Test fun SemVer逐段比數字() {
        assertEquals(1, ReleaseAssets.compareSemVer("1.0.10", "1.0.9"))
        assertEquals(-1, ReleaseAssets.compareSemVer("1.0.9", "1.0.10"))
        assertEquals(0, ReleaseAssets.compareSemVer("v1.2.3", "1.2.3"))
        assertEquals(1, ReleaseAssets.compareSemVer("2.0", "1.9.9"))
        assertEquals(0, ReleaseAssets.compareSemVer("1.0", "1.0.0"))
        assertEquals(1, ReleaseAssets.compareSemVer("v1.1.0", "1.0.99"))
    }

    @Test fun 從tag取版號() {
        assertEquals("1.0.1", ReleaseAssets.versionFromTag("v1.0.1"))
        assertEquals("", ReleaseAssets.versionFromTag(null))
    }

    @Test fun 只挑SpeedTest開頭的apk() {
        val assets = listOf(
            ReleaseAssets.Asset("Other_1.0.1.apk", "https://x/Other_1.0.1.apk"),
            ReleaseAssets.Asset("SpeedTest_1.0.1.apk.sha256", "https://x/a.sha256"),
            ReleaseAssets.Asset("SpeedTest_1.0.1.apk", "https://x/SpeedTest_1.0.1.apk"),
        )
        assertEquals("SpeedTest_1.0.1.apk", ReleaseAssets.pickApk(assets)!!.name)
        assertNull(ReleaseAssets.pickApk(listOf(ReleaseAssets.Asset("app-release.apk", "https://x/a.apk"))))
        assertNull(ReleaseAssets.pickApk(listOf(ReleaseAssets.Asset("SpeedTest_1.apk", ""))))
        assertNull(ReleaseAssets.pickApk(emptyList()))
    }
}
