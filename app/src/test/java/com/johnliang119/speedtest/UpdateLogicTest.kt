package com.johnliang119.speedtest

import com.johnliang119.speedtest.update.Asset
import com.johnliang119.speedtest.update.ReleaseAssets
import com.johnliang119.speedtest.update.SemVer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UpdateLogicTest {
    @Test fun SemVer逐段比數字() {
        assertEquals(1, SemVer.compare("1.0.10", "1.0.9"))
        assertEquals(-1, SemVer.compare("1.0.9", "1.0.10"))
        assertEquals(0, SemVer.compare("v1.2.0", "1.2"))
        assertEquals(1, SemVer.compare("2.0.0", "1.99.99"))
        assertEquals(1, SemVer.compare("v1.0.1", "1.0.0"))
        assertEquals(0, SemVer.compare("1.0.0", "1.0.0"))
    }

    @Test fun 自tag取版本號() {
        assertEquals("1.0.7", SemVer.fromTag("v1.0.7"))
        assertEquals("", SemVer.fromTag(null))
    }

    @Test fun 只挑SpeedTest開頭的apk() {
        val assets = listOf(
            Asset("checksums.txt", "https://x/checksums.txt"),
            Asset("Other_1.0.1.apk", "https://x/Other_1.0.1.apk"),
            Asset("SpeedTest_1.0.1.apk", "https://x/SpeedTest_1.0.1.apk"),
        )
        assertEquals("SpeedTest_1.0.1.apk", ReleaseAssets.pickApk(assets)?.name)
    }

    @Test fun 大小寫不拘且需http網址() {
        assertEquals("speedtest_2.0.0.APK", ReleaseAssets.pickApk(listOf(Asset("speedtest_2.0.0.APK", "https://x/a")))?.name)
        assertNull(ReleaseAssets.pickApk(listOf(Asset("SpeedTest_1.0.1.apk", ""))))
        assertNull(ReleaseAssets.pickApk(listOf(Asset("SpeedTest_1.0.1.msi", "https://x/a"))))
        assertNull(ReleaseAssets.pickApk(emptyList()))
    }
}
