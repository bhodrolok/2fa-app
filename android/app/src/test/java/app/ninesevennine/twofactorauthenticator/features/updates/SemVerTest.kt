package app.ninesevennine.twofactorauthenticator.features.updates

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SemVerTest {
    @Test
    fun parsesStableAndBetaVersions() {
        assertEquals(SemVer(1, 2, 3), SemVer.parse("1.2.3"))
        assertEquals(SemVer(1, 2, 3, beta = 4), SemVer.parse("1.2.3-beta.4"))
        assertEquals("1.2.3-beta.4", SemVer.parse("1.2.3-beta.4")?.versionName)
        assertEquals("v1.2.3", SemVer.parse("1.2.3")?.tagName)
        assertEquals("v1.2.3-beta.4", SemVer.parse("1.2.3-beta.4")?.tagName)
    }

    @Test
    fun rejectsMalformedVersions() {
        listOf(
            "",
            "1",
            "1.2",
            "1.2.3.4",
            "v1.2.3",
            "1.2.3-rc.1",
            "1.2.3-beta",
            "1.2.3-beta.",
            "1.2.3-beta.-1",
            "01.2.3",
            "1.02.3",
            "1.2.03",
            "1.2.3-beta.01",
            "1.2sp3",
            "999999999999.0.0",
        ).forEach { value ->
            assertNull(SemVer.parse(value))
        }
    }

    @Test
    fun parsesOnlyVPrefixedTags() {
        assertEquals(SemVer(2, 0, 0), SemVer.parseTag("v2.0.0"))
        assertEquals(SemVer(2, 0, 0, beta = 1), SemVer.parseTag(" v2.0.0-beta.1 "))
        assertNull(SemVer.parseTag("2.0.0"))
        assertNull(SemVer.parseTag("release-2.0.0"))
        assertNull(SemVer.parseTag("v2.0"))
    }

    @Test
    fun comparesCoreVersionNumerically() {
        assertTrue(SemVer.parse("1.2.3")!! > SemVer.parse("1.2.2")!!)
        assertTrue(SemVer.parse("1.10.0")!! > SemVer.parse("1.9.9")!!)
        assertTrue(SemVer.parse("2.0.0")!! > SemVer.parse("1.99.99")!!)
        assertTrue(SemVer.parse("1.2.10")!! > SemVer.parse("1.2.9")!!)
        assertEquals(0, SemVer.parse("1.2.3")!!.compareTo(SemVer.parse("1.2.3")!!))
    }

    @Test
    fun stableSortsAfterPrereleaseAndBetasSortNumerically() {
        assertTrue(SemVer.parse("1.2.3")!! > SemVer.parse("1.2.3-beta.9")!!)
        assertTrue(SemVer.parse("1.2.3-beta.10")!! > SemVer.parse("1.2.3-beta.2")!!)
        assertTrue(SemVer.parse("1.3.0-beta.1")!! > SemVer.parse("1.2.99")!!)
        assertTrue(SemVer.parse("1.2.3-beta.1")!! > SemVer.parse("1.2.2")!!)
    }

    @Test
    fun compareVersionNamesReturnsNullForMalformedInput() {
        assertEquals(0, compareVersionNames("1.2.3", "1.2.3"))
        assertTrue(compareVersionNames("1.3.0-beta.1", "1.2.3")!! > 0)
        assertNull(compareVersionNames("1.2sp3", "1.2.3"))
        assertNull(compareVersionNames("1.2.3", "bad"))
    }
}
