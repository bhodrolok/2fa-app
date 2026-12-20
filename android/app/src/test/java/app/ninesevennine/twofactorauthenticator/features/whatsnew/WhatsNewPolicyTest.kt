package app.ninesevennine.twofactorauthenticator.features.whatsnew

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WhatsNewPolicyTest {
    @Test
    fun showsAfterUpgradeWhenPersistedVersionDiffersAndLeavesMarkerUntilDismissal() {
        val resolution = WhatsNewPolicy.resolve(
            isStandardFlavor = true,
            currentVersion = "1.3.0",
            persistedVersion = "1.2.3",
            timestamps = PackageTimestamps(firstInstallTime = 1_000L, lastUpdateTime = 1_000L),
            hasNotes = true,
        )

        assertTrue(resolution.showDialog)
        assertNull(resolution.persistVersion)
    }

    @Test
    fun showsUpgradeFromVersionWithoutMarkerUsingInstallTimestamps() {
        val resolution = WhatsNewPolicy.resolve(
            isStandardFlavor = true,
            currentVersion = "1.3.0",
            persistedVersion = null,
            timestamps = PackageTimestamps(firstInstallTime = 1_000L, lastUpdateTime = 2_000L),
            hasNotes = true,
        )

        assertTrue(resolution.showDialog)
        assertNull(resolution.persistVersion)
    }

    @Test
    fun neverShowsOnFreshInstallAndRecordsCurrentVersion() {
        val resolution = WhatsNewPolicy.resolve(
            isStandardFlavor = true,
            currentVersion = "1.3.0",
            persistedVersion = null,
            timestamps = PackageTimestamps(firstInstallTime = 1_000L, lastUpdateTime = 1_000L),
            hasNotes = true,
        )

        assertFalse(resolution.showDialog)
        assertEquals("1.3.0", resolution.persistVersion)
    }

    @Test
    fun doesNotTreatEarlierLastUpdateTimeAsUpgrade() {
        val resolution = WhatsNewPolicy.resolve(
            isStandardFlavor = true,
            currentVersion = "1.3.0",
            persistedVersion = null,
            timestamps = PackageTimestamps(firstInstallTime = 2_000L, lastUpdateTime = 1_000L),
            hasNotes = true,
        )

        assertFalse(resolution.showDialog)
        assertEquals("1.3.0", resolution.persistVersion)
    }

    @Test
    fun hidesAfterCurrentVersionWasHandled() {
        val resolution = WhatsNewPolicy.resolve(
            isStandardFlavor = true,
            currentVersion = "1.3.0",
            persistedVersion = "1.3.0",
            timestamps = PackageTimestamps(firstInstallTime = 1_000L, lastUpdateTime = 2_000L),
            hasNotes = true,
        )

        assertFalse(resolution.showDialog)
        assertNull(resolution.persistVersion)
    }

    @Test
    fun neverShowsOnNonStandardFlavorAndDoesNotPersist() {
        val fresh = WhatsNewPolicy.resolve(
            isStandardFlavor = false,
            currentVersion = "1.3.0",
            persistedVersion = null,
            timestamps = PackageTimestamps(firstInstallTime = 1_000L, lastUpdateTime = 1_000L),
            hasNotes = true,
        )
        assertFalse(fresh.showDialog)
        assertNull(fresh.persistVersion)

        val upgrade = WhatsNewPolicy.resolve(
            isStandardFlavor = false,
            currentVersion = "1.3.0",
            persistedVersion = "1.2.3",
            timestamps = PackageTimestamps(firstInstallTime = 1_000L, lastUpdateTime = 2_000L),
            hasNotes = true,
        )
        assertFalse(upgrade.showDialog)
        assertNull(upgrade.persistVersion)
    }

    @Test
    fun hidesWhenPersistedVersionIsNewer() {
        val resolution = WhatsNewPolicy.resolve(
            isStandardFlavor = true,
            currentVersion = "1.2.3",
            persistedVersion = "1.3.0",
            timestamps = PackageTimestamps(firstInstallTime = 1_000L, lastUpdateTime = 2_000L),
            hasNotes = true,
        )

        assertFalse(resolution.showDialog)
        assertNull(resolution.persistVersion)
    }

    @Test
    fun hidesAndRecordsVersionWhenNoCuratedNotesExist() {
        val fresh = WhatsNewPolicy.resolve(
            isStandardFlavor = true,
            currentVersion = "1.3.0",
            persistedVersion = null,
            timestamps = PackageTimestamps(firstInstallTime = 1_000L, lastUpdateTime = 1_000L),
            hasNotes = false,
        )
        assertFalse(fresh.showDialog)
        assertEquals("1.3.0", fresh.persistVersion)

        val upgrade = WhatsNewPolicy.resolve(
            isStandardFlavor = true,
            currentVersion = "1.3.0",
            persistedVersion = "1.2.3",
            timestamps = PackageTimestamps(firstInstallTime = 1_000L, lastUpdateTime = 2_000L),
            hasNotes = false,
        )
        assertFalse(upgrade.showDialog)
        assertEquals("1.3.0", upgrade.persistVersion)

        val current = WhatsNewPolicy.resolve(
            isStandardFlavor = true,
            currentVersion = "1.3.0",
            persistedVersion = "1.3.0",
            timestamps = PackageTimestamps(firstInstallTime = 1_000L, lastUpdateTime = 2_000L),
            hasNotes = false,
        )
        assertFalse(current.showDialog)
        assertNull(current.persistVersion)
    }

    @Test
    fun ignoresBlankCurrentVersion() {
        val resolution = WhatsNewPolicy.resolve(
            isStandardFlavor = true,
            currentVersion = "   ",
            persistedVersion = null,
            timestamps = PackageTimestamps(firstInstallTime = 1_000L, lastUpdateTime = 2_000L),
            hasNotes = true,
        )

        assertFalse(resolution.showDialog)
        assertNull(resolution.persistVersion)
    }

    @Test
    fun blankPersistedMarkerFallsBackToInstallTimestamps() {
        val upgrade = WhatsNewPolicy.resolve(
            isStandardFlavor = true,
            currentVersion = "1.3.0",
            persistedVersion = "   ",
            timestamps = PackageTimestamps(firstInstallTime = 1_000L, lastUpdateTime = 2_000L),
            hasNotes = true,
        )
        assertTrue(upgrade.showDialog)
        assertNull(upgrade.persistVersion)

        val fresh = WhatsNewPolicy.resolve(
            isStandardFlavor = true,
            currentVersion = "1.3.0",
            persistedVersion = "",
            timestamps = PackageTimestamps(firstInstallTime = 1_000L, lastUpdateTime = 1_000L),
            hasNotes = true,
        )
        assertFalse(fresh.showDialog)
        assertEquals("1.3.0", fresh.persistVersion)
    }

    @Test
    fun comparesPrereleaseAndStableVersions() {
        val stableUpgrade = WhatsNewPolicy.resolve(
            isStandardFlavor = true,
            currentVersion = "1.3.0",
            persistedVersion = "1.3.0-beta.1",
            timestamps = PackageTimestamps(firstInstallTime = 1_000L, lastUpdateTime = 1_000L),
            hasNotes = true,
        )
        assertTrue(stableUpgrade.showDialog)

        val betaDowngrade = WhatsNewPolicy.resolve(
            isStandardFlavor = true,
            currentVersion = "1.3.0-beta.1",
            persistedVersion = "1.3.0",
            timestamps = PackageTimestamps(firstInstallTime = 1_000L, lastUpdateTime = 2_000L),
            hasNotes = true,
        )
        assertFalse(betaDowngrade.showDialog)
    }

    @Test
    fun dismissalMarkerTrimsVersionAndRejectsBlank() {
        assertEquals("1.3.0", WhatsNewPolicy.dismissalMarker(" 1.3.0 "))
        assertNull(WhatsNewPolicy.dismissalMarker("   "))
    }

    @Test
    fun groupsNotesInOrderAndOmitsEmptySections() {
        val all = WhatsNewNotes(
            new = listOf("new one"),
            fixes = listOf("fix one"),
            improvements = listOf("improvement one"),
        )
        val allGroups = all.grouped()
        assertEquals(
            listOf(WhatsNewGroup.NEW, WhatsNewGroup.FIXES, WhatsNewGroup.IMPROVEMENTS),
            allGroups.map { it.first },
        )
        assertEquals(listOf("new one"), allGroups[0].second)
        assertEquals(listOf("fix one"), allGroups[1].second)
        assertEquals(listOf("improvement one"), allGroups[2].second)
        assertFalse(all.isEmpty())

        val sparse = WhatsNewNotes(
            new = listOf("new one"),
            fixes = emptyList(),
            improvements = listOf("improvement one"),
        )
        assertEquals(
            listOf(WhatsNewGroup.NEW, WhatsNewGroup.IMPROVEMENTS),
            sparse.grouped().map { it.first },
        )

        val blankOnly = WhatsNewNotes(
            new = listOf(" "),
            fixes = emptyList(),
            improvements = listOf(""),
        )
        assertTrue(blankOnly.grouped().isEmpty())
        assertTrue(blankOnly.isEmpty())
    }
}
