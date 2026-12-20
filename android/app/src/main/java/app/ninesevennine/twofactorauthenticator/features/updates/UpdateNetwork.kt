package app.ninesevennine.twofactorauthenticator.features.updates

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Minimal public GitHub Releases HTTP client and asset downloader.
 *
 * Uses only GET requests with static headers. No cookies, auth headers,
 * device identifiers or app data are sent. Redirects are disabled in the
 * HTTP client and followed manually through [UpdateUrlPolicy] so every
 * destination is validated before connecting.
 */
internal object UpdateNetwork {
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000
    private const val MAX_JSON_BYTES = 2 * 1024 * 1024

    private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)

    suspend fun fetchReleases(): List<GitHubRelease> {
        val releases = mutableListOf<GitHubRelease>()
        var page = 1
        while (page <= UpdateConfig.MAX_RELEASE_PAGES) {
            currentCoroutineContext().ensureActive()
            val url = "${UpdateConfig.RELEASES_API_BASE_URL}" +
                "?per_page=${UpdateConfig.RELEASE_PAGE_SIZE}&page=$page"
            val payload = fetchText(
                url = url,
                maxBytes = MAX_JSON_BYTES,
                validateInitial = UpdateUrlPolicy::isAllowedReleasesApiUrl,
                resolveRedirect = { currentUrl, location, redirectsSoFar ->
                    UpdateUrlPolicy.resolveApiRedirect(currentUrl, location, redirectsSoFar)
                },
            )
            val pageReleases = ReleaseMetadata.parseReleases(payload)
            releases += pageReleases
            if (pageReleases.size < UpdateConfig.RELEASE_PAGE_SIZE) break
            page++
        }
        return releases
    }

    suspend fun fetchReleaseText(
        url: String,
        versionName: String,
        assetName: String,
        maxBytes: Int,
    ): String = fetchText(
        url = url,
        maxBytes = maxBytes,
        validateInitial = { candidate ->
            UpdateUrlPolicy.isAllowedReleaseAssetUrl(candidate, versionName, assetName)
        },
        resolveRedirect = { currentUrl, location, redirectsSoFar ->
            UpdateUrlPolicy.resolveAssetRedirect(
                currentUrl = currentUrl,
                locationHeader = location,
                versionName = versionName,
                assetName = assetName,
                redirectsSoFar = redirectsSoFar,
            )
        },
    )

    suspend fun downloadReleaseAsset(
        url: String,
        versionName: String,
        assetName: String,
        destination: File,
        maxBytes: Long,
        onProgress: (Int) -> Unit,
    ) {
        downloadToFile(
            initialUrl = url,
            destination = destination,
            maxBytes = maxBytes,
            onProgress = onProgress,
            validateInitial = { candidate ->
                UpdateUrlPolicy.isAllowedReleaseAssetUrl(candidate, versionName, assetName)
            },
            resolveRedirect = { currentUrl, location, redirectsSoFar ->
                UpdateUrlPolicy.resolveAssetRedirect(
                    currentUrl = currentUrl,
                    locationHeader = location,
                    versionName = versionName,
                    assetName = assetName,
                    redirectsSoFar = redirectsSoFar,
                )
            },
        )
    }

    private suspend fun fetchText(
        url: String,
        maxBytes: Int,
        validateInitial: (String) -> Boolean,
        resolveRedirect: (String, String?, Int) -> RedirectDecision,
    ): String {
        val connection = openWithRedirects(url, validateInitial, resolveRedirect)
        try {
            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                throw UpdateException(httpErrorMessage(connection, code, "GitHub request"))
            }
            val length = connection.contentLengthLong
            if (length > maxBytes) {
                throw UpdateException("GitHub response is too large")
            }
            return connection.inputStream.use { readLimited(it, maxBytes) }
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun downloadToFile(
        initialUrl: String,
        destination: File,
        maxBytes: Long,
        onProgress: (Int) -> Unit,
        validateInitial: (String) -> Boolean,
        resolveRedirect: (String, String?, Int) -> RedirectDecision,
    ) {
        val connection = openWithRedirects(initialUrl, validateInitial, resolveRedirect)
        var completed = false
        try {
            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                throw UpdateException(httpErrorMessage(connection, code, "Update download"))
            }

            val total = connection.contentLengthLong
            if (total > maxBytes) {
                throw UpdateException("Update APK exceeds maximum allowed size")
            }

            destination.parentFile?.let { parent ->
                if (!parent.exists() && !parent.mkdirs()) {
                    throw IOException("Unable to create updates directory")
                }
            }

            var downloaded = 0L
            var lastPercent = -1
            onProgress(0)
            connection.inputStream.use { input ->
                FileOutputStream(destination).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        currentCoroutineContext().ensureActive()
                        downloaded += read
                        if (downloaded > maxBytes) {
                            throw UpdateException("Update APK exceeds maximum allowed size")
                        }
                        output.write(buffer, 0, read)

                        if (total > 0) {
                            val percent = ((downloaded * 100) / total).toInt().coerceIn(0, 100)
                            if (percent != lastPercent) {
                                lastPercent = percent
                                onProgress(percent)
                            }
                        }
                    }
                    output.fd.sync()
                }
            }

            if (downloaded <= 0) {
                throw UpdateException("Downloaded update APK is empty")
            }
            if (total > 0 && downloaded != total) {
                throw UpdateException("Update download was interrupted")
            }
            onProgress(100)
            completed = true
        } finally {
            connection.disconnect()
            if (!completed) {
                destination.delete()
            }
        }
    }

    private suspend fun openWithRedirects(
        initialUrl: String,
        validateInitial: (String) -> Boolean,
        resolveRedirect: (String, String?, Int) -> RedirectDecision,
    ): HttpURLConnection {
        if (!validateInitial(initialUrl)) {
            throw UpdateException("Update URL is not allowed")
        }

        var currentUrl = initialUrl
        var redirectsFollowed = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            val connection = openGet(currentUrl)
            val code = try {
                connection.responseCode
            } catch (e: Exception) {
                connection.disconnect()
                throw e
            }

            if (code !in REDIRECT_CODES) {
                return connection
            }

            val location = connection.getHeaderField("Location")
            connection.disconnect()

            when (val decision = resolveRedirect(currentUrl, location, redirectsFollowed)) {
                is RedirectDecision.Reject -> {
                    throw UpdateException("Update redirect rejected: ${decision.reason}")
                }
                is RedirectDecision.Follow -> {
                    if (redirectsFollowed >= UpdateUrlPolicy.MAX_REDIRECTS) {
                        throw UpdateException("Update redirect rejected: Too many redirects")
                    }
                    currentUrl = decision.url
                    redirectsFollowed++
                }
            }
        }
    }

    private fun openGet(urlString: String): HttpURLConnection {
        val uri = try {
            URI(urlString)
        } catch (e: Exception) {
            throw UpdateException("Malformed update URL", e)
        }
        if (!uri.scheme.equals("https", ignoreCase = true) ||
            uri.host.isNullOrEmpty() ||
            !uri.userInfo.isNullOrEmpty() ||
            (uri.port != -1 && uri.port != 443)
        ) {
            throw UpdateException("Refusing insecure or nonstandard update URL")
        }

        val connection = try {
            uri.toURL().openConnection() as HttpURLConnection
        } catch (e: Exception) {
            throw UpdateException("Unable to open update connection", e)
        }
        connection.requestMethod = "GET"
        connection.connectTimeout = CONNECT_TIMEOUT_MS
        connection.readTimeout = READ_TIMEOUT_MS
        connection.instanceFollowRedirects = false
        connection.useCaches = false
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        connection.setRequestProperty("User-Agent", UpdateConfig.USER_AGENT)
        connection.setRequestProperty("X-GitHub-Api-Version", UpdateConfig.GITHUB_API_VERSION)
        return connection
    }

    private fun httpErrorMessage(
        connection: HttpURLConnection,
        code: Int,
        operation: String,
    ): String {
        val remaining = connection.getHeaderField("X-RateLimit-Remaining")
        if ((code == 403 || code == 429) && remaining == "0") {
            return "$operation failed: GitHub API rate limit reached, try again later"
        }
        return "$operation failed (HTTP $code)"
    }

    private suspend fun readLimited(input: InputStream, maxBytes: Int): String {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        var total = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > maxBytes) {
                throw UpdateException("GitHub response is too large")
            }
            output.write(buffer, 0, read)
        }
        return output.toString(Charsets.UTF_8.name())
    }
}
