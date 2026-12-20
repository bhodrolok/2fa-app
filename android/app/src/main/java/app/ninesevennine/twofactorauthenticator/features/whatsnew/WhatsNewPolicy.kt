package app.ninesevennine.twofactorauthenticator.features.whatsnew

import app.ninesevennine.twofactorauthenticator.features.updates.compareVersionNames

enum class WhatsNewGroup {
    NEW,
    FIXES,
    IMPROVEMENTS,
}

data class WhatsNewNotes(
    val new: List<String> = emptyList(),
    val fixes: List<String> = emptyList(),
    val improvements: List<String> = emptyList(),
) {
    fun grouped(): List<Pair<WhatsNewGroup, List<String>>> = buildList {
        val newItems = new.filter { it.isNotBlank() }
        if (newItems.isNotEmpty()) add(WhatsNewGroup.NEW to newItems)

        val fixItems = fixes.filter { it.isNotBlank() }
        if (fixItems.isNotEmpty()) add(WhatsNewGroup.FIXES to fixItems)

        val improvementItems = improvements.filter { it.isNotBlank() }
        if (improvementItems.isNotEmpty()) add(WhatsNewGroup.IMPROVEMENTS to improvementItems)
    }

    fun isEmpty(): Boolean = grouped().isEmpty()
}

data class PackageTimestamps(
    val firstInstallTime: Long,
    val lastUpdateTime: Long,
)

data class WhatsNewResolution(
    val showDialog: Boolean,
    val persistVersion: String? = null,
)

object WhatsNewPolicy {
    fun resolve(
        isStandardFlavor: Boolean,
        currentVersion: String,
        persistedVersion: String?,
        timestamps: PackageTimestamps,
        hasNotes: Boolean,
    ): WhatsNewResolution {
        if (!isStandardFlavor) return WhatsNewResolution(showDialog = false)

        val version = currentVersion.trim()
        if (version.isEmpty()) return WhatsNewResolution(showDialog = false)

        val marker = persistedVersion?.trim()?.takeIf { it.isNotEmpty() }
        if (!hasNotes) {
            return WhatsNewResolution(
                showDialog = false,
                persistVersion = version.takeIf { it != marker },
            )
        }

        if (marker != null) {
            if (marker == version) return WhatsNewResolution(showDialog = false)

            val comparison = compareVersionNames(version, marker)
            if (comparison != null && comparison < 0) {
                return WhatsNewResolution(showDialog = false)
            }

            return WhatsNewResolution(showDialog = true)
        }

        if (timestamps.lastUpdateTime > timestamps.firstInstallTime) {
            return WhatsNewResolution(showDialog = true)
        }

        return WhatsNewResolution(showDialog = false, persistVersion = version)
    }

    fun dismissalMarker(currentVersion: String): String? =
        currentVersion.trim().takeIf { it.isNotEmpty() }
}
