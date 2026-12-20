package app.ninesevennine.twofactorauthenticator.features.updates

import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

/**
 * SHA-256 checksum parsing and streaming verification helpers.
 */
object Checksum {
    private val HEX_64 = Regex("^[0-9a-fA-F]{64}$")
    private val SHA256SUM_LINE = Regex("""^([0-9a-fA-F]{64})[ \t]+[*]?(.+)$""")

    /**
     * Parse `sha256sum` output in the contract format:
     * `<hex>  <filename>` (an optional binary `*` marker is also tolerated).
     *
     * If [expectedFileName] is provided, the file name in the checksum line
     * must match exactly. Returns null for malformed content.
     */
    fun parseSha256Sum(content: String, expectedFileName: String? = null): String? {
        val nonBlankLines = content
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (nonBlankLines.size != 1) return null

        val match = SHA256SUM_LINE.matchEntire(nonBlankLines.single()) ?: return null
        val hex = match.groupValues[1].lowercase()
        if (!HEX_64.matches(hex)) return null

        val fileName = match.groupValues[2].trim()
        if (fileName.isEmpty()) return null
        if (expectedFileName != null && fileName != expectedFileName) return null

        return hex
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.toHex()
    }

    fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().toHex()
    }

    fun verifySha256(file: File, expectedHex: String): Boolean {
        if (!HEX_64.matches(expectedHex)) return false
        if (!file.isFile) return false

        val actual = try {
            sha256Hex(file)
        } catch (_: Exception) {
            return false
        }
        return MessageDigest.isEqual(
            expectedHex.lowercase().toByteArray(Charsets.US_ASCII),
            actual.toByteArray(Charsets.US_ASCII),
        )
    }

    private fun ByteArray.toHex(): String = buildString(size * 2) {
        for (byte in this@toHex) {
            val value = byte.toInt() and 0xff
            append(HEX_CHARS[value ushr 4])
            append(HEX_CHARS[value and 0x0f])
        }
    }

    private const val HEX_CHARS = "0123456789abcdef"
}

sealed interface VerificationResult {
    data object Valid : VerificationResult
    data class Invalid(val reason: String) : VerificationResult
}

/**
 * Verification gate run before an update APK is offered for installation.
 * Pure file/certificate logic so failure paths are unit testable.
 */
object UpdateVerifier {
    fun verifyChecksum(
        apkFile: File,
        sha256FileContent: String,
        expectedApkFileName: String,
    ): VerificationResult {
        val expected = Checksum.parseSha256Sum(sha256FileContent, expectedApkFileName)
            ?: return VerificationResult.Invalid("Invalid SHA-256 checksum file for $expectedApkFileName")

        if (!apkFile.isFile) {
            return VerificationResult.Invalid("Downloaded APK file is missing")
        }
        if (!Checksum.verifySha256(apkFile, expected)) {
            return VerificationResult.Invalid("APK SHA-256 checksum does not match release checksum")
        }
        return VerificationResult.Valid
    }

    /**
     * The Android package installer uses versionCode ordering for updates;
     * reject candidates that are not strictly newer than the installed app.
     */
    fun verifyVersionCode(
        installedLongVersionCode: Long,
        candidateLongVersionCode: Long,
    ): VerificationResult {
        if (candidateLongVersionCode <= 0L) {
            return VerificationResult.Invalid("Update APK has an invalid version code")
        }
        if (candidateLongVersionCode <= installedLongVersionCode) {
            return VerificationResult.Invalid("Update APK version code is not newer than the installed app")
        }
        return VerificationResult.Valid
    }

    /**
     * Verify the APK is signed by exactly one certificate whose SHA-256
     * fingerprint is in the pinned release certificate set.
     *
     * An empty pinned set fails closed.
     */
    fun verifySignerCertificates(
        signerCertificateSha256Hexes: List<String>,
        pinnedCertificateSha256Hexes: Set<String>,
    ): VerificationResult {
        val pinned = pinnedCertificateSha256Hexes
            .mapNotNull(::normalizeSha256Fingerprint)
            .toSet()
        if (pinned.isEmpty()) {
            return VerificationResult.Invalid("No pinned release signing certificate configured")
        }
        if (signerCertificateSha256Hexes.isEmpty()) {
            return VerificationResult.Invalid("APK has no signing certificate")
        }
        if (signerCertificateSha256Hexes.size != 1) {
            return VerificationResult.Invalid("APK must be signed by exactly one certificate")
        }

        val actual = normalizeSha256Fingerprint(signerCertificateSha256Hexes.single())
            ?: return VerificationResult.Invalid("Malformed APK signing certificate fingerprint")
        if (actual !in pinned) {
            return VerificationResult.Invalid("APK signing certificate does not match the pinned release certificate")
        }
        return VerificationResult.Valid
    }
}

/**
 * Normalize a SHA-256 fingerprint from hex, `AA:BB:...` or whitespace-separated
 * column form. Returns lowercase hex or null when malformed.
 */
fun normalizeSha256Fingerprint(raw: String): String? {
    val cleaned = raw
        .trim()
        .removePrefix("sha-256=")
        .removePrefix("SHA-256=")
        .filterNot { it == ':' || it == ' ' || it == '\t' || it == '-' || it == '_' }
        .lowercase()
    return cleaned.takeIf { SHA256_HEX.matches(it) }
}

private val SHA256_HEX = Regex("^[0-9a-f]{64}$")
