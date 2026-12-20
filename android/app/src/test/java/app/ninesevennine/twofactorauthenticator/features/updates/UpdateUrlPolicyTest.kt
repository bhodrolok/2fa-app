package app.ninesevennine.twofactorauthenticator.features.updates

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateUrlPolicyTest {
    private val version = "1.2.3"
    private val apkName = "2fa-app-v1.2.3-arm64-v8a.apk"
    private val checksumName = "$apkName.sha256"
    private val initialApkUrl =
        "https://github.com/bhodrolok/2fa-app/releases/download/v1.2.3/$apkName"
    private val initialChecksumUrl =
        "https://github.com/bhodrolok/2fa-app/releases/download/v1.2.3/$checksumName"

    @Test
    fun acceptsExactRepositoryReleaseAssetUrls() {
        assertTrue(UpdateUrlPolicy.isAllowedReleaseAssetUrl(initialApkUrl, version, apkName))
        assertTrue(UpdateUrlPolicy.isAllowedReleaseAssetUrl(initialChecksumUrl, version, checksumName))
        assertTrue(
            UpdateUrlPolicy.isAllowedReleaseAssetUrl(
                "https://github.com:443/bhodrolok/2fa-app/releases/download/v1.2.3/$apkName",
                version,
                apkName,
            )
        )
    }

    @Test
    fun rejectsNonStrictInitialAssetUrls() {
        val blocked = listOf(
            "http://github.com/bhodrolok/2fa-app/releases/download/v1.2.3/$apkName",
            "https://github.com:8443/bhodrolok/2fa-app/releases/download/v1.2.3/$apkName",
            "https://user:pass@github.com/bhodrolok/2fa-app/releases/download/v1.2.3/$apkName",
            "https://objects.githubusercontent.com/bhodrolok/2fa-app/releases/download/v1.2.3/$apkName",
            "https://evil.githubusercontent.com/bhodrolok/2fa-app/releases/download/v1.2.3/$apkName",
            "https://github.com/other/2fa-app/releases/download/v1.2.3/$apkName",
            "https://github.com/bhodrolok/2fa-app/releases/download/v1.2.4/$apkName",
            "https://github.com/bhodrolok/2fa-app/releases/download/v1.2.3/other.apk",
            "https://github.com/bhodrolok/2fa-app/releases/download/v1.2.3/$apkName?download=1",
            "https://github.com/bhodrolok/2fa-app/releases/download/v1.2.3/$apkName#frag",
            "https://github.com/bhodrolok/2fa-app/releases/download/v1.2.3/$apkName/",
            "https://github.com/bhodrolok/2fa-app/releases/latest/download/$apkName",
            "file:///tmp/$apkName",
            "not a url",
        )
        blocked.forEach { url ->
            assertFalse("Should reject: $url", UpdateUrlPolicy.isAllowedReleaseAssetUrl(url, version, apkName))
        }
    }

    @Test
    fun validatesReleasesApiUrls() {
        assertTrue(
            UpdateUrlPolicy.isAllowedReleasesApiUrl(
                "https://api.github.com/repos/bhodrolok/2fa-app/releases",
            )
        )
        assertTrue(
            UpdateUrlPolicy.isAllowedReleasesApiUrl(
                "https://api.github.com/repos/bhodrolok/2fa-app/releases?per_page=100&page=3",
            )
        )
        assertFalse(
            UpdateUrlPolicy.isAllowedReleasesApiUrl(
                "https://api.github.com/repos/other/2fa-app/releases?per_page=100&page=1",
            )
        )
        assertFalse(
            UpdateUrlPolicy.isAllowedReleasesApiUrl(
                "http://api.github.com/repos/bhodrolok/2fa-app/releases?per_page=100&page=1",
            )
        )
        assertFalse(
            UpdateUrlPolicy.isAllowedReleasesApiUrl(
                "https://api.github.com:8443/repos/bhodrolok/2fa-app/releases?per_page=100&page=1",
            )
        )
        assertFalse(
            UpdateUrlPolicy.isAllowedReleasesApiUrl(
                "https://api.github.com/repos/bhodrolok/2fa-app/releases?per_page=500&page=1",
            )
        )
    }

    @Test
    fun acceptsAllowedAbsoluteAndRelativeAssetRedirects() {
        val toObjects = UpdateUrlPolicy.resolveAssetRedirect(
            currentUrl = initialApkUrl,
            locationHeader = "https://objects.githubusercontent.com/github-production-release-asset/123?token=abc",
            versionName = version,
            assetName = apkName,
            redirectsSoFar = 0,
        )
        assertTrue(toObjects is RedirectDecision.Follow)
        assertEquals(
            "https://objects.githubusercontent.com/github-production-release-asset/123?token=abc",
            (toObjects as RedirectDecision.Follow).url,
        )

        val toReleaseAssets = UpdateUrlPolicy.resolveAssetRedirect(
            currentUrl = initialApkUrl,
            locationHeader = "https://release-assets.githubusercontent.com/path/file.apk?sig=1",
            versionName = version,
            assetName = apkName,
            redirectsSoFar = 1,
        )
        assertTrue(toReleaseAssets is RedirectDecision.Follow)

        val relative = UpdateUrlPolicy.resolveAssetRedirect(
            currentUrl = "https://objects.githubusercontent.com/path/file.apk?token=1",
            locationHeader = "next?token=2",
            versionName = version,
            assetName = apkName,
            redirectsSoFar = 2,
        )
        assertTrue(relative is RedirectDecision.Follow)
        assertEquals(
            "https://objects.githubusercontent.com/path/next?token=2",
            (relative as RedirectDecision.Follow).url,
        )

        val toGithubExact = UpdateUrlPolicy.resolveAssetRedirect(
            currentUrl = initialApkUrl,
            locationHeader = initialApkUrl,
            versionName = version,
            assetName = apkName,
            redirectsSoFar = 0,
        )
        assertTrue(toGithubExact is RedirectDecision.Follow)
    }

    @Test
    fun rejectsUnsafeOrUnexpectedAssetRedirects() {
        val blockedLocations = listOf(
            null,
            "",
            "   ",
            "http://objects.githubusercontent.com/path/file.apk",
            "https://objects.githubusercontent.com:8443/path/file.apk",
            "https://user:pass@objects.githubusercontent.com/path/file.apk",
            "https://evil.githubusercontent.com/path/file.apk",
            "https://github.com.evil.example/path/file.apk",
            "https://github.com/bhodrolok/other/releases/download/v1.2.3/$apkName",
            "https://github.com/bhodrolok/2fa-app/releases/download/v1.2.4/$apkName",
            "https://github.com/bhodrolok/2fa-app/releases/download/v1.2.3/$apkName?download=1",
            "https://github.com/bhodrolok/2fa-app/releases/download/v1.2.3/$apkName#frag",
            "https://objects.githubusercontent.com/path/file.apk#frag",
            "https://evil.example/objects.githubusercontent.com",
            "//evil.example/path/file.apk",
            "http://[::1",
            "/path/%zz",
            "bad location with spaces",
        )
        blockedLocations.forEach { location ->
            val decision = UpdateUrlPolicy.resolveAssetRedirect(
                currentUrl = initialApkUrl,
                locationHeader = location,
                versionName = version,
                assetName = apkName,
                redirectsSoFar = 0,
            )
            assertTrue("Should reject redirect location: $location", decision is RedirectDecision.Reject)
        }

        val badCurrent = UpdateUrlPolicy.resolveAssetRedirect(
            currentUrl = "not-a-url",
            locationHeader = "https://objects.githubusercontent.com/path/file.apk",
            versionName = version,
            assetName = apkName,
            redirectsSoFar = 0,
        )
        assertTrue(badCurrent is RedirectDecision.Reject)
    }

    @Test
    fun enforcesAssetRedirectLimit() {
        val fifthAllowed = UpdateUrlPolicy.resolveAssetRedirect(
            currentUrl = initialApkUrl,
            locationHeader = "https://objects.githubusercontent.com/path/file.apk",
            versionName = version,
            assetName = apkName,
            redirectsSoFar = UpdateUrlPolicy.MAX_REDIRECTS - 1,
        )
        assertTrue(fifthAllowed is RedirectDecision.Follow)

        val sixthRejected = UpdateUrlPolicy.resolveAssetRedirect(
            currentUrl = initialApkUrl,
            locationHeader = "https://objects.githubusercontent.com/path/file.apk",
            versionName = version,
            assetName = apkName,
            redirectsSoFar = UpdateUrlPolicy.MAX_REDIRECTS,
        )
        assertTrue(sixthRejected is RedirectDecision.Reject)
        assertEquals("Too many redirects", (sixthRejected as RedirectDecision.Reject).reason)
    }

    @Test
    fun validatesApiRedirectsAndLimit() {
        val allowed = UpdateUrlPolicy.resolveApiRedirect(
            currentUrl = "https://api.github.com/repos/bhodrolok/2fa-app/releases?per_page=100&page=1",
            locationHeader = "https://api.github.com/repos/bhodrolok/2fa-app/releases?per_page=100&page=2",
            redirectsSoFar = 0,
        )
        assertTrue(allowed is RedirectDecision.Follow)

        val relative = UpdateUrlPolicy.resolveApiRedirect(
            currentUrl = "https://api.github.com/repos/bhodrolok/2fa-app/releases?per_page=100&page=1",
            locationHeader = "/repos/bhodrolok/2fa-app/releases?per_page=100&page=2",
            redirectsSoFar = 1,
        )
        assertTrue(relative is RedirectDecision.Follow)

        listOf(
            null,
            "",
            "https://evil.example/repos/bhodrolok/2fa-app/releases",
            "https://api.github.com/repos/other/2fa-app/releases?per_page=100&page=1",
            "http://api.github.com/repos/bhodrolok/2fa-app/releases",
            "https://api.github.com:8443/repos/bhodrolok/2fa-app/releases",
            "https://user@api.github.com/repos/bhodrolok/2fa-app/releases",
            "http://[::1",
            "bad location with spaces",
        ).forEach { location ->
            val decision = UpdateUrlPolicy.resolveApiRedirect(
                currentUrl = "https://api.github.com/repos/bhodrolok/2fa-app/releases?per_page=100&page=1",
                locationHeader = location,
                redirectsSoFar = 0,
            )
            assertTrue("Should reject API redirect: $location", decision is RedirectDecision.Reject)
        }

        val overLimit = UpdateUrlPolicy.resolveApiRedirect(
            currentUrl = "https://api.github.com/repos/bhodrolok/2fa-app/releases?per_page=100&page=1",
            locationHeader = "https://api.github.com/repos/bhodrolok/2fa-app/releases?per_page=100&page=2",
            redirectsSoFar = UpdateUrlPolicy.MAX_REDIRECTS,
        )
        assertTrue(overLimit is RedirectDecision.Reject)
    }
}
