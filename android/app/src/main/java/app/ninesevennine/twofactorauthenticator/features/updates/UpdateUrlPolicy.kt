package app.ninesevennine.twofactorauthenticator.features.updates

import java.net.URI

sealed interface RedirectDecision {
    data class Follow(val url: String) : RedirectDecision
    data class Reject(val reason: String) : RedirectDecision
}

/**
 * Strict URL and redirect policy for GitHub Releases metadata and assets.
 *
 * Initial release asset URLs must map exactly to the expected repository,
 * release tag and asset file name. Redirects are followed manually and each
 * destination is validated against the allowed GitHub asset delivery hosts.
 */
object UpdateUrlPolicy {
    const val MAX_REDIRECTS = 5

    const val GITHUB_HOST = "github.com"
    const val API_HOST = "api.github.com"

    val ALLOWED_ASSET_HOSTS: Set<String> = setOf(
        GITHUB_HOST,
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
    )

    private val API_QUERY_REGEX = Regex("""^per_page=100&page=[1-9]\d{0,3}$""")

    fun expectedReleaseAssetPath(versionName: String, assetName: String): String =
        "/bhodrolok/2fa-app/releases/download/v$versionName/$assetName"

    /**
     * Strict initial APK/checksum asset URL: HTTPS, standard port 443 or
     * implicit, no userinfo, github.com, exact repository release path for
     * the expected tag and file name, and no query or fragment.
     */
    fun isAllowedReleaseAssetUrl(
        rawUrl: String,
        versionName: String,
        assetName: String,
    ): Boolean {
        val uri = parseHttpsStandardUrl(rawUrl) ?: return false
        if (!uri.host.equals(GITHUB_HOST, ignoreCase = true)) return false
        if (uri.rawQuery != null || uri.rawFragment != null) return false
        return uri.path == expectedReleaseAssetPath(versionName, assetName)
    }

    fun isAllowedReleasesApiUrl(rawUrl: String): Boolean {
        val uri = parseHttpsStandardUrl(rawUrl) ?: return false
        if (!uri.host.equals(API_HOST, ignoreCase = true)) return false
        if (uri.path != UpdateConfig.RELEASES_API_PATH) return false
        if (uri.rawFragment != null) return false
        val query = uri.rawQuery ?: return true
        return API_QUERY_REGEX.matches(query)
    }

    fun resolveAssetRedirect(
        currentUrl: String,
        locationHeader: String?,
        versionName: String,
        assetName: String,
        redirectsSoFar: Int,
        maxRedirects: Int = MAX_REDIRECTS,
    ): RedirectDecision {
        if (redirectsSoFar >= maxRedirects) {
            return RedirectDecision.Reject("Too many redirects")
        }
        val next = resolveRedirectLocation(currentUrl, locationHeader)
            ?: return RedirectDecision.Reject("Malformed or missing redirect location")
        if (!isSecureStandardHttpsUrl(next)) {
            return RedirectDecision.Reject("Redirect target must be HTTPS on standard port 443 without userinfo")
        }
        val host = next.host.lowercase()
        if (host !in ALLOWED_ASSET_HOSTS) {
            return RedirectDecision.Reject("Redirect target host is not allowed")
        }
        if (next.rawFragment != null) {
            return RedirectDecision.Reject("Redirect target must not contain a fragment")
        }
        if (host == GITHUB_HOST) {
            if (next.path != expectedReleaseAssetPath(versionName, assetName) || next.rawQuery != null) {
                return RedirectDecision.Reject("Redirect target is outside the expected release asset path")
            }
        } else if (next.path.isNullOrEmpty() || !next.path.startsWith("/")) {
            return RedirectDecision.Reject("Redirect target path is invalid")
        }
        return RedirectDecision.Follow(next.toASCIIString())
    }

    fun resolveApiRedirect(
        currentUrl: String,
        locationHeader: String?,
        redirectsSoFar: Int,
        maxRedirects: Int = MAX_REDIRECTS,
    ): RedirectDecision {
        if (redirectsSoFar >= maxRedirects) {
            return RedirectDecision.Reject("Too many redirects")
        }
        val next = resolveRedirectLocation(currentUrl, locationHeader)
            ?: return RedirectDecision.Reject("Malformed or missing redirect location")
        if (!isSecureStandardHttpsUrl(next)) {
            return RedirectDecision.Reject("Redirect target must be HTTPS on standard port 443 without userinfo")
        }
        if (!isAllowedReleasesApiUrl(next.toASCIIString())) {
            return RedirectDecision.Reject("Redirect target is outside the expected releases API")
        }
        return RedirectDecision.Follow(next.toASCIIString())
    }

    private fun resolveRedirectLocation(currentUrl: String, locationHeader: String?): URI? {
        if (locationHeader.isNullOrBlank()) return null
        val base = parseHttpsStandardUrl(currentUrl) ?: return null
        val resolved = try {
            base.resolve(locationHeader.trim())
        } catch (_: IllegalArgumentException) {
            return null
        }
        if (resolved.host.isNullOrEmpty()) return null
        return resolved
    }

    private fun parseHttpsStandardUrl(rawUrl: String): URI? {
        val uri = try {
            URI(rawUrl)
        } catch (_: Exception) {
            return null
        }
        if (!isSecureStandardHttpsUrl(uri)) return null
        return uri
    }

    private fun isSecureStandardHttpsUrl(uri: URI): Boolean {
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        if (uri.host.isNullOrEmpty()) return false
        if (!uri.userInfo.isNullOrEmpty()) return false
        if (uri.port != -1 && uri.port != 443) return false
        return true
    }
}
