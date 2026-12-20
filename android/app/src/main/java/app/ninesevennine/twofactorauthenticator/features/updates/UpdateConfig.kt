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
     * SHA-256 fingerprint of the release signing certificate (hex, colons
     * optional), derived from the release keystore used by the stable build.
     *
     * Pinned in source so an attacker controlling a release asset cannot
     * substitute a differently signed APK. An empty value fails closed and
     * disables installation until the release signing certificate is pinned.
     *
     * Required setup (after the release keystore/build from #3/#4 exists):
     *  1. Build a signed release APK with the release keystore.
     *  2. Run `apksigner verify --print-certs <release.apk>` (or
     *     `keytool -list -v -keystore <release.jks> -alias <alias>`).
     *  3. Paste the certificate's SHA-256 digest here as 64 hex characters.
     *
     * Never derive this value from the mutable GitHub release body at runtime.
     */
    const val PINNED_RELEASE_CERTIFICATE_SHA256 = ""

    val pinnedReleaseCertificateSha256: Set<String>
        get() {
            val normalized = normalizeSha256Fingerprint(PINNED_RELEASE_CERTIFICATE_SHA256)
                ?: return emptySet()
            return setOf(normalized)
        }
}
