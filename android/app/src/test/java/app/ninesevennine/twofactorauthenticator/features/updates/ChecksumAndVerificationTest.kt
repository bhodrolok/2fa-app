package app.ninesevennine.twofactorauthenticator.features.updates

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ChecksumAndVerificationTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val abcSha256 = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
    private val pinned = "AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99:" +
        "aa:bb:cc:dd:ee:ff:00:11:22:33:44:55:66:77:88:99"

    @Test
    fun computesSha256Hex() {
        assertEquals(abcSha256, Checksum.sha256Hex("abc".toByteArray()))
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            Checksum.sha256Hex(ByteArray(0)),
        )
    }

    @Test
    fun parsesContractSha256SumFormat() {
        val name = "2fa-app-v1.2.3-arm64-v8a.apk"
        assertEquals(abcSha256, Checksum.parseSha256Sum("$abcSha256  $name\n", name))
        assertEquals(abcSha256.uppercase(), Checksum.parseSha256Sum("${abcSha256.uppercase()}  $name", null)?.uppercase())
        assertEquals(abcSha256, Checksum.parseSha256Sum("$abcSha256 *$name", name))
        assertEquals(abcSha256, Checksum.parseSha256Sum("$abcSha256\t$name", name))
    }

    @Test
    fun rejectsMalformedOrMismatchedSha256SumFiles() {
        val name = "2fa-app-v1.2.3-arm64-v8a.apk"
        assertNull(Checksum.parseSha256Sum("", name))
        assertNull(Checksum.parseSha256Sum(abcSha256, name))
        assertNull(Checksum.parseSha256Sum("$abcSha256  ", name))
        assertNull(Checksum.parseSha256Sum("${abcSha256.dropLast(1)}  $name", name))
        assertNull(Checksum.parseSha256Sum("${abcSha256}zz  $name", name))
        assertNull(Checksum.parseSha256Sum("$abcSha256  other.apk", name))
        assertNull(Checksum.parseSha256Sum("$abcSha256  $name\n$abcSha256  $name", name))
        assertNull(Checksum.parseSha256Sum("not-a-checksum  $name", name))
    }

    @Test
    fun verifiesFileHashAndMismatch() {
        val file = temporaryFolder.newFile("update.apk")
        file.writeText("abc")

        assertTrue(Checksum.verifySha256(file, abcSha256))
        assertTrue(Checksum.verifySha256(file, abcSha256.uppercase()))
        assertFalse(Checksum.verifySha256(file, "0".repeat(64)))
        assertFalse(Checksum.verifySha256(file, "not-hex"))
        assertFalse(Checksum.verifySha256(File(temporaryFolder.root, "missing.apk"), abcSha256))
    }

    @Test
    fun updateVerifierAcceptsValidChecksumAndRejectsFailures() {
        val apkName = "2fa-app-v1.2.3-arm64-v8a.apk"
        val apk = temporaryFolder.newFile(apkName)
        apk.writeText("abc")
        val validChecksum = "$abcSha256  $apkName\n"

        assertEquals(
            VerificationResult.Valid,
            UpdateVerifier.verifyChecksum(apk, validChecksum, apkName),
        )

        val wrongHash = "0".repeat(64)
        val wrongHashResult = UpdateVerifier.verifyChecksum(apk, "$wrongHash  $apkName", apkName)
        assertTrue(wrongHashResult is VerificationResult.Invalid)

        val wrongNameResult = UpdateVerifier.verifyChecksum(apk, "$abcSha256  other.apk", apkName)
        assertTrue(wrongNameResult is VerificationResult.Invalid)

        val inFile = temporaryFolder.newFile("checksum.sha256")
        inFile.writeText(validChecksum)
        val missingApkResult = UpdateVerifier.verifyChecksum(
            File(temporaryFolder.root, "missing.apk"),
            validChecksum,
            apkName,
        )
        assertTrue(missingApkResult is VerificationResult.Invalid)

        apk.writeText("tampered")
        val tamperedResult = UpdateVerifier.verifyChecksum(apk, validChecksum, apkName)
        assertTrue(tamperedResult is VerificationResult.Invalid)
    }

    @Test
    fun enforcesStrictlyIncreasingVersionCode() {
        assertEquals(
            VerificationResult.Valid,
            UpdateVerifier.verifyVersionCode(installedLongVersionCode = 100, candidateLongVersionCode = 101),
        )
        assertTrue(
            UpdateVerifier.verifyVersionCode(100, 100) is VerificationResult.Invalid
        )
        assertTrue(
            UpdateVerifier.verifyVersionCode(100, 99) is VerificationResult.Invalid
        )
        assertTrue(
            UpdateVerifier.verifyVersionCode(0, 0) is VerificationResult.Invalid
        )
        assertTrue(
            UpdateVerifier.verifyVersionCode(100, 0) is VerificationResult.Invalid
        )
        assertTrue(
            UpdateVerifier.verifyVersionCode(100, -5) is VerificationResult.Invalid
        )
    }

    @Test
    fun normalizesFingerprintsAndAcceptsPinnedCertificate() {
        val normalized = normalizeSha256Fingerprint(pinned)
        assertEquals(
            "aabbccddeeff00112233445566778899aabbccddeeff00112233445566778899",
            normalized,
        )
        assertNull(normalizeSha256Fingerprint("not-a-fingerprint"))
        assertNull(normalizeSha256Fingerprint("aa:bb"))

        assertEquals(
            VerificationResult.Valid,
            UpdateVerifier.verifySignerCertificates(
                signerCertificateSha256Hexes = listOf(normalized!!),
                pinnedCertificateSha256Hexes = setOf(pinned),
            ),
        )
    }

    @Test
    fun rejectsInvalidSigningCertificates() {
        val cert = "1".repeat(64)

        val mismatch = UpdateVerifier.verifySignerCertificates(
            signerCertificateSha256Hexes = listOf(cert),
            pinnedCertificateSha256Hexes = setOf("2".repeat(64)),
        )
        assertTrue(mismatch is VerificationResult.Invalid)

        val emptyPins = UpdateVerifier.verifySignerCertificates(
            signerCertificateSha256Hexes = listOf(cert),
            pinnedCertificateSha256Hexes = emptySet(),
        )
        assertTrue(emptyPins is VerificationResult.Invalid)

        val malformedPins = UpdateVerifier.verifySignerCertificates(
            signerCertificateSha256Hexes = listOf(cert),
            pinnedCertificateSha256Hexes = setOf("bad-pin"),
        )
        assertTrue(malformedPins is VerificationResult.Invalid)

        val noSigner = UpdateVerifier.verifySignerCertificates(
            signerCertificateSha256Hexes = emptyList(),
            pinnedCertificateSha256Hexes = setOf(cert),
        )
        assertTrue(noSigner is VerificationResult.Invalid)

        val multipleSigners = UpdateVerifier.verifySignerCertificates(
            signerCertificateSha256Hexes = listOf(cert, "3".repeat(64)),
            pinnedCertificateSha256Hexes = setOf(cert, "3".repeat(64)),
        )
        assertTrue(multipleSigners is VerificationResult.Invalid)

        val malformedSigner = UpdateVerifier.verifySignerCertificates(
            signerCertificateSha256Hexes = listOf("not-hex"),
            pinnedCertificateSha256Hexes = setOf(cert),
        )
        assertTrue(malformedSigner is VerificationResult.Invalid)
    }

    @Test
    fun defaultPinnedCertificateIsFailClosedUntilConfigured() {
        if (UpdateConfig.PINNED_RELEASE_CERTIFICATE_SHA256.isBlank()) {
            val result = UpdateVerifier.verifySignerCertificates(
                signerCertificateSha256Hexes = listOf("a".repeat(64)),
                pinnedCertificateSha256Hexes = UpdateConfig.pinnedReleaseCertificateSha256,
            )
            assertTrue(result is VerificationResult.Invalid)
        } else {
            assertFalse(UpdateConfig.pinnedReleaseCertificateSha256.isEmpty())
        }
    }
}
