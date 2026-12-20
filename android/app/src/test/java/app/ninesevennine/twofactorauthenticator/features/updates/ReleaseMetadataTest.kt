package app.ninesevennine.twofactorauthenticator.features.updates

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseMetadataTest {
    private val apkAsset = "2fa-app-v1.3.0-arm64-v8a.apk"
    private val shaAsset = "$apkAsset.sha256"

    @Test
    fun parsesGitHubReleasesPayloadAndSkipsMalformedEntries() {
        val payload = """
            [
              {
                "tag_name": "v1.3.0",
                "name": "1.3.0",
                "body": "## Changelog\n- Added OTA updates\n\nMin Android: 12 / API 31\nCommit: abc123",
                "prerelease": false,
                "draft": false,
                "extra_field": true,
                "assets": [
                  {
                    "name": "$apkAsset",
                    "browser_download_url": "https://github.com/bhodrolok/2fa-app/releases/download/v1.3.0/$apkAsset",
                    "size": 1234
                  },
                  {
                    "name": "$shaAsset",
                    "browser_download_url": "https://github.com/bhodrolok/2fa-app/releases/download/v1.3.0/$shaAsset"
                  }
                ]
              },
              { "name": "missing tag" },
              { "tag_name": "", "assets": [] },
              {
                "tag_name": "v1.4.0-beta.1",
                "prerelease": true,
                "draft": false,
                "assets": []
              },
              null
            ]
        """.trimIndent()

        val releases = ReleaseMetadata.parseReleases(payload)
        assertEquals(2, releases.size)
        val release = releases.first()
        assertEquals("v1.3.0", release.tagName)
        assertFalse(release.prerelease)
        assertFalse(release.draft)
        assertEquals(2, release.assets.size)
        assertEquals(1234L, release.assets.first().size)
        assertTrue(releases[1].prerelease)
    }

    @Test
    fun malformedRootPayloadThrows() {
        val threw = try {
            ReleaseMetadata.parseReleases("""{"message":"not an array"}""")
            false
        } catch (e: UpdateException) {
            true
        }
        assertTrue(threw)
    }

    @Test
    fun selectsNewestEligibleStableReleaseWithAssetsAndChangelog() {
        val releases = listOf(
            release(
                tag = "v1.3.0",
                body = "## Changelog\n- Added OTA updates\n- Improved downloads\n\nMin Android: 12 / API 31",
                assets = listOf(apkAsset, shaAsset),
            ),
            release(
                tag = "v1.2.0",
                assets = listOf("2fa-app-v1.2.0-arm64-v8a.apk", "2fa-app-v1.2.0-arm64-v8a.apk.sha256"),
            ),
            release(
                tag = "v9.0.0",
                draft = true,
                assets = listOf("2fa-app-v9.0.0-arm64-v8a.apk", "2fa-app-v9.0.0-arm64-v8a.apk.sha256"),
            ),
            release(
                tag = "v4.0.0-beta.1",
                prerelease = true,
                assets = listOf(
                    "2fa-app-v4.0.0-beta.1-arm64-v8a.apk",
                    "2fa-app-v4.0.0-beta.1-arm64-v8a.apk.sha256",
                ),
            ),
            release(
                tag = "v1.9.0",
                assets = listOf("2fa-app-v1.9.0-arm64-v8a.apk"),
            ),
            release(
                tag = "v1.8.0",
                assets = listOf(
                    "2fa-app-v1.8.0-arm64-v8a.apk" to
                        "http://github.com/bhodrolok/2fa-app/releases/download/v1.8.0/2fa-app-v1.8.0-arm64-v8a.apk",
                    "2fa-app-v1.8.0-arm64-v8a.apk.sha256" to
                        "https://github.com/bhodrolok/2fa-app/releases/download/v1.8.0/2fa-app-v1.8.0-arm64-v8a.apk.sha256",
                ),
            ),
            release(
                tag = "v1.7.0-rc.1",
                assets = listOf("2fa-app-v1.7.0-rc.1-arm64-v8a.apk", "2fa-app-v1.7.0-rc.1-arm64-v8a.apk.sha256"),
            ),
            release(
                tag = "v1.1.0",
                assets = listOf("2fa-app-v1.1.0-arm64-v8a.apk", "2fa-app-v1.1.0-arm64-v8a.apk.sha256"),
            ),
        )

        val result = ReleaseSelector.selectUpdate("1.2.0", releases)
        assertTrue(result is UpdateState.Available)
        result as UpdateState.Available
        assertEquals("1.3.0", result.versionName)
        assertEquals(
            "https://github.com/bhodrolok/2fa-app/releases/download/v1.3.0/$apkAsset",
            result.downloadUrl,
        )
        assertEquals(
            "https://github.com/bhodrolok/2fa-app/releases/download/v1.3.0/$shaAsset",
            result.sha256Url,
        )
        assertEquals("Added OTA updates\nImproved downloads", result.changelogSnippet)
    }

    @Test
    fun ignoresPrereleasesUnlessExplicitlyEnabled() {
        val betaApk = "2fa-app-v1.4.0-beta.1-arm64-v8a.apk"
        val betaSha = "$betaApk.sha256"
        val releases = listOf(
            release(
                tag = "v1.4.0-beta.1",
                prerelease = true,
                assets = listOf(betaApk, betaSha),
            ),
        )

        assertEquals(UpdateState.UpToDate, ReleaseSelector.selectUpdate("1.3.0", releases))
        val enabled = ReleaseSelector.selectUpdate("1.3.0", releases, includePrereleases = true)
        assertTrue(enabled is UpdateState.Available)
        assertEquals("1.4.0-beta.1", (enabled as UpdateState.Available).versionName)
    }

    @Test
    fun prereleaseTagIsTreatedAsPrereleaseEvenIfFlagMissing() {
        val apk = "2fa-app-v1.4.0-beta.1-arm64-v8a.apk"
        val releases = listOf(
            release(
                tag = "v1.4.0-beta.1",
                prerelease = false,
                assets = listOf(apk, "$apk.sha256"),
            ),
        )
        assertEquals(UpdateState.UpToDate, ReleaseSelector.selectUpdate("1.3.0", releases))
    }

    @Test
    fun returnsUpToDateForInstalledNewerOrEqualVersion() {
        val releases = listOf(
            release(
                tag = "v1.2.0",
                assets = listOf("2fa-app-v1.2.0-arm64-v8a.apk", "2fa-app-v1.2.0-arm64-v8a.apk.sha256"),
            ),
        )
        assertEquals(UpdateState.UpToDate, ReleaseSelector.selectUpdate("1.2.0", releases))
        assertEquals(UpdateState.UpToDate, ReleaseSelector.selectUpdate("1.3.0", releases))
        assertEquals(UpdateState.UpToDate, ReleaseSelector.selectUpdate("1.3.0", emptyList()))
    }

    @Test
    fun returnsErrorForMalformedInstalledVersion() {
        val result = ReleaseSelector.selectUpdate("1.2sp3", emptyList())
        assertTrue(result is UpdateState.Error)
    }

    @Test
    fun extractsChangelogFromDedicatedSectionAndDropsMetadata() {
        val body = """
            # 2fa 1.3.0

            Some intro text.

            ## What's new
            - Added **in-app updates**
            - Fixed [download crash](https://github.com/bhodrolok/2fa-app/issues/1)
              - [x] Verified checksums
            - *Polish* translations

            ## Release metadata
            Min Android: 12 / API 31
            arm64-v8a
            Commit: deadbeef
            Signing certificate SHA-256 fingerprint: aa:bb:cc
        """.trimIndent()

        val snippet = ReleaseMetadata.changelogSnippet(body)
        assertEquals(
            "Added in-app updates\nFixed download crash\nVerified checksums\nPolish translations",
            snippet,
        )
    }

    @Test
    fun changelogFallsBackToBodyWhenNoHeadingAndRespectsLimits() {
        val body = "Line one\n\nLine two\nLine three\nLine four"
        assertEquals("Line one\nLine two", ReleaseMetadata.changelogSnippet(body, maxLines = 2))

        val longBody = "A".repeat(50)
        val snippet = ReleaseMetadata.changelogSnippet(longBody, maxLines = 1, maxChars = 10)
        assertEquals("AAAAAAAAAA...", snippet)

        assertEquals("", ReleaseMetadata.changelogSnippet(null))
        assertEquals("", ReleaseMetadata.changelogSnippet("   \n "))
    }

    private fun release(
        tag: String,
        body: String = "## Changelog\n- Update $tag",
        prerelease: Boolean = false,
        draft: Boolean = false,
        assets: List<Any> = emptyList(),
    ): GitHubRelease {
        val version = SemVer.parseTag(tag)?.versionName ?: tag.removePrefix("v")
        val parsedAssets = assets.map { asset ->
            val (name, explicitUrl) = when (asset) {
                is Pair<*, *> -> asset.first as String to asset.second as String
                else -> asset as String to null
            }
            val url = explicitUrl
                ?: "https://github.com/bhodrolok/2fa-app/releases/download/v$version/$name"
            ReleaseAsset(name = name, browserDownloadUrl = url)
        }
        return GitHubRelease(
            tagName = tag,
            name = version,
            body = body,
            prerelease = prerelease,
            draft = draft,
            assets = parsedAssets,
        )
    }
}
