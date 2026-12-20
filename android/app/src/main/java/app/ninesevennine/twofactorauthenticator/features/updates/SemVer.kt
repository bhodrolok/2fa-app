package app.ninesevennine.twofactorauthenticator.features.updates

/**
 * Semantic version used by release tags and `versionName`.
 *
 * Format: `MAJOR.MINOR.PATCH` with an optional `-beta.N` prerelease suffix.
 * Stable releases sort after prereleases with the same core version.
 */
data class SemVer(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val beta: Int? = null,
) : Comparable<SemVer> {
    val isPrerelease: Boolean
        get() = beta != null

    val versionName: String
        get() = buildString {
            append(major).append('.').append(minor).append('.').append(patch)
            if (beta != null) {
                append("-beta.").append(beta)
            }
        }

    val tagName: String
        get() = "v$versionName"

    override fun compareTo(other: SemVer): Int {
        compareValues(major, other.major).let { if (it != 0) return it }
        compareValues(minor, other.minor).let { if (it != 0) return it }
        compareValues(patch, other.patch).let { if (it != 0) return it }

        if (beta == null && other.beta == null) return 0
        if (beta == null) return 1
        if (other.beta == null) return -1
        return compareValues(beta, other.beta)
    }

    companion object {
        private val VERSION_NAME_REGEX = Regex(
            """^(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)(?:-beta\.(0|[1-9]\d*))?$"""
        )

        /**
         * Parse a strict `versionName` (`MAJOR.MINOR.PATCH[-beta.N]`).
         * Returns null for malformed values.
         */
        fun parse(value: String): SemVer? {
            val match = VERSION_NAME_REGEX.matchEntire(value.trim()) ?: return null
            val major = match.groupValues[1].toIntOrNull() ?: return null
            val minor = match.groupValues[2].toIntOrNull() ?: return null
            val patch = match.groupValues[3].toIntOrNull() ?: return null
            val betaGroup = match.groups[4]
            val beta = if (betaGroup != null) {
                match.groupValues[4].toIntOrNull() ?: return null
            } else {
                null
            }

            return SemVer(major, minor, patch, beta)
        }

        /**
         * Parse a release tag (`v<versionName>`). Tags without the leading `v`
         * are rejected so malformed releases are ignored.
         */
        fun parseTag(tagName: String): SemVer? {
            val trimmed = tagName.trim()
            if (!trimmed.startsWith("v")) return null
            return parse(trimmed.substring(1))
        }
    }
}

/**
 * Compare two version names. Returns null if either side is not valid semver.
 */
fun compareVersionNames(left: String, right: String): Int? {
    val leftVersion = SemVer.parse(left) ?: return null
    val rightVersion = SemVer.parse(right) ?: return null
    return leftVersion.compareTo(rightVersion)
}
