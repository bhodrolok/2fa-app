package app.ninesevennine.twofactorauthenticator.features.updates

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

data class ReleaseAsset(
    val name: String,
    val browserDownloadUrl: String,
    val size: Long? = null,
)

data class GitHubRelease(
    val tagName: String,
    val name: String?,
    val body: String?,
    val prerelease: Boolean,
    val draft: Boolean,
    val assets: List<ReleaseAsset>,
)

/**
 * Parsing of GitHub Releases API payloads and release notes. Pure Kotlin so it
 * can be unit tested without Android or network access.
 */
object ReleaseMetadata {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun apkAssetName(versionName: String): String =
        "2fa-app-v$versionName-arm64-v8a.apk"

    fun checksumAssetName(versionName: String): String =
        "${apkAssetName(versionName)}.sha256"

    /**
     * Parse the JSON array returned by `GET /repos/{owner}/{repo}/releases`.
     * Individually malformed entries are skipped; a malformed payload throws.
     */
    fun parseReleases(payload: String): List<GitHubRelease> {
        val root = json.parseToJsonElement(payload)
        if (root !is JsonArray) {
            throw UpdateException("Unexpected releases response")
        }

        return root.mapNotNull { element ->
            (element as? JsonObject)?.let(::parseRelease)
        }
    }

    private fun parseRelease(obj: JsonObject): GitHubRelease? {
        val tagName = obj.string("tag_name")?.trim().orEmpty()
        if (tagName.isEmpty()) return null

        val assets = (obj["assets"] as? JsonArray)
            ?.mapNotNull { (it as? JsonObject)?.let(::parseAsset) }
            .orEmpty()

        return GitHubRelease(
            tagName = tagName,
            name = obj.string("name"),
            body = obj.string("body"),
            prerelease = obj.boolean("prerelease") ?: false,
            draft = obj.boolean("draft") ?: false,
            assets = assets,
        )
    }

    private fun parseAsset(obj: JsonObject): ReleaseAsset? {
        val name = obj.string("name")?.trim().orEmpty()
        val url = obj.string("browser_download_url")?.trim().orEmpty()
        if (name.isEmpty() || url.isEmpty()) return null
        return ReleaseAsset(
            name = name,
            browserDownloadUrl = url,
            size = obj["size"]?.let { (it as? JsonPrimitive)?.longOrNull },
        )
    }

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.boolean(key: String): Boolean? =
        (this[key] as? JsonPrimitive)?.booleanOrNull

    /**
     * Extract a short plain-text changelog from a GitHub release body.
     * Prefers a dedicated changelog/changes/highlights section and strips
     * release metadata lines (ABI, min Android, commit, certificate, etc.).
     */
    fun changelogSnippet(
        body: String?,
        maxLines: Int = 6,
        maxChars: Int = 420,
    ): String {
        if (body.isNullOrBlank() || maxLines <= 0 || maxChars <= 0) return ""

        val lines = body
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .lines()

        val section = preferredSection(lines) ?: lines
        val cleaned = section
            .asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .filterNot { isMetadataLine(it) }
            .map(::cleanMarkdownLine)
            .filter { it.isNotEmpty() }
            .take(maxLines)
            .toList()

        if (cleaned.isEmpty()) return ""

        val snippet = cleaned.joinToString("\n")
        if (snippet.length <= maxChars) return snippet

        return snippet.take(maxChars).trimEnd() + "..."
    }

    private fun preferredSection(lines: List<String>): List<String>? {
        val headingIndex = lines.indexOfFirst { line ->
            val heading = line.trim()
            HEADING_REGEX.matchEntire(heading)?.let { match ->
                CHANGELOG_HEADING_REGEX.matches(match.groupValues[2].trim())
            } ?: false
        }
        if (headingIndex < 0) return null

        val result = mutableListOf<String>()
        for (index in headingIndex + 1 until lines.size) {
            val line = lines[index]
            if (HEADING_REGEX.matches(line.trim())) break
            result += line
        }
        return result.takeIf { it.any(String::isNotBlank) }
    }

    private fun isMetadataLine(line: String): Boolean {
        val normalized = cleanMarkdownLine(line).lowercase()
        if (normalized.isEmpty()) return true
        if (normalized.startsWith("min android") || normalized.startsWith("minimum android")) return true
        if (normalized.startsWith("min ") && normalized.contains("android")) return true
        if (normalized.startsWith("android ") && normalized.contains("api")) return true
        if (normalized.startsWith("api ") && normalized.contains("android")) return true
        if (normalized == "arm64-v8a" || normalized == "arm64") return true
        if (normalized.startsWith("abi:") || normalized.startsWith("arch:")) return true
        if (normalized.startsWith("commit") && normalized.contains(":")) return true
        if (normalized.startsWith("signing certificate") || normalized.startsWith("certificate fingerprint")) return true
        if (normalized.startsWith("sha-256 fingerprint") || normalized.startsWith("sha256 fingerprint")) return true
        return false
    }

    private fun cleanMarkdownLine(line: String): String {
        var value = line.trim()
        value = value.replace(HEADING_PREFIX_REGEX, "")
        value = value.replace(LIST_PREFIX_REGEX, "")
        value = value.replace(CHECKBOX_PREFIX_REGEX, "")
        value = value.replace(LIST_PREFIX_REGEX, "")
        value = LINK_REGEX.replace(value) { it.groupValues[1] }
        value = value.replace("**", "").replace("__", "").replace("`", "")
        value = value.replace("*", "").replace("_", "")
        return value.replace(WHITESPACE_REGEX, " ").trim()
    }

    private val HEADING_REGEX = Regex("""^(#{1,6})\s*(.+?)\s*$""")
    private val CHANGELOG_HEADING_REGEX = Regex(
        """^(changelog|changes|what'?s changed|what'?s new|highlights|release notes)$""",
        RegexOption.IGNORE_CASE,
    )
    private val HEADING_PREFIX_REGEX = Regex("""^#{1,6}\s*""")
    private val CHECKBOX_PREFIX_REGEX = Regex("""^\[[ xX]]\s*""")
    private val LIST_PREFIX_REGEX = Regex("""^[-*+]\s+""")
    private val LINK_REGEX = Regex("""\[([^\]]+)]\([^)]*\)""")
    private val WHITESPACE_REGEX = Regex("""\s+""")
}

/**
 * Selects the newest eligible release for the installed version.
 */
object ReleaseSelector {
    fun selectUpdate(
        installedVersionName: String,
        releases: List<GitHubRelease>,
        includePrereleases: Boolean = false,
    ): UpdateState {
        val installed = SemVer.parse(installedVersionName)
            ?: return UpdateState.Error("Installed app version is not a recognized release version")

        val eligible = releases
            .asSequence()
            .filterNot { it.draft }
            .mapNotNull { release ->
                val version = SemVer.parseTag(release.tagName) ?: return@mapNotNull null
                if (!includePrereleases && (release.prerelease || version.isPrerelease)) {
                    return@mapNotNull null
                }
                release to version
            }
            .filter { (_, version) -> version > installed }
            .sortedByDescending { (_, version) -> version }
            .mapNotNull { (release, version) ->
                val versionName = version.versionName
                val apkName = ReleaseMetadata.apkAssetName(versionName)
                val checksumName = ReleaseMetadata.checksumAssetName(versionName)
                val apkAsset = release.assets.firstOrNull { it.name == apkName } ?: return@mapNotNull null
                val checksumAsset = release.assets.firstOrNull { it.name == checksumName } ?: return@mapNotNull null
                if (!UpdateUrlPolicy.isAllowedReleaseAssetUrl(
                        apkAsset.browserDownloadUrl,
                        versionName,
                        apkName,
                    )
                ) {
                    return@mapNotNull null
                }
                if (!UpdateUrlPolicy.isAllowedReleaseAssetUrl(
                        checksumAsset.browserDownloadUrl,
                        versionName,
                        checksumName,
                    )
                ) {
                    return@mapNotNull null
                }

                Triple(versionName, release, apkAsset to checksumAsset)
            }
            .firstOrNull()
            ?: return UpdateState.UpToDate

        val (versionName, release, assets) = eligible
        val (apkAsset, checksumAsset) = assets
        return UpdateState.Available(
            versionName = versionName,
            changelogSnippet = ReleaseMetadata.changelogSnippet(release.body),
            downloadUrl = apkAsset.browserDownloadUrl,
            sha256Url = checksumAsset.browserDownloadUrl,
        )
    }

}

class UpdateException(message: String, cause: Throwable? = null) : Exception(message, cause)
