package app.ninesevennine.twofactorauthenticator.features.updates

/**
 * Fixed configuration for GitHub Releases based updates.
 *
 * Update checks are manual only. Requests contain no authenticator data,
 * identifiers or credentials; only public GitHub Releases endpoints are used.
 */
object UpdateConfig {
    const val REPOSITORY_OWNER = "bhodrolok"
    const val REPOSITORY_NAME = "2fa-app"
    const val REPOSITORY_URL = "https://github.com/$REPOSITORY_OWNER/$REPOSITORY_NAME"

    const val RELEASES_API_PATH =
        "/repos/$REPOSITORY_OWNER/$REPOSITORY_NAME/releases"
    const val RELEASES_API_BASE_URL = "https://api.github.com$RELEASES_API_PATH"
    const val RELEASE_PAGE_SIZE = 100
    const val MAX_RELEASE_PAGES = 5

    const val USER_AGENT = "2fa-app-ota"
    const val GITHUB_API_VERSION = "2022-11-28"

    const val UPDATES_DIRECTORY = "updates"

    /**
     * SHA-256 fingerprint of the public release signing certificate, as
     * normalized 64 lowercase hex characters.
     *
     * Pinned in source so an attacker controlling a release asset cannot
     * substitute a differently signed APK. An empty or malformed value fails
     * closed and disables installation.
     *
     * Never derive this value from the mutable GitHub release body at runtime.
     */
    const val PINNED_RELEASE_CERTIFICATE_SHA256 =
        "e8e46fb5de9136a8a85b8000617ec628411f1012b52d38b623bd5ae3c402c7a6"

    val pinnedReleaseCertificateSha256: Set<String>
        get() {
            val normalized = normalizeSha256Fingerprint(PINNED_RELEASE_CERTIFICATE_SHA256)
                ?: return emptySet()
            return setOf(normalized)
        }
}
