package app.ninesevennine.twofactorauthenticator.features.updates

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.io.File

/**
 * Android PackageManager based verification of the downloaded APK before it
 * is offered for installation:
 *  - same package name as the installed app
 *  - matching release versionName
 *  - strictly increasing longVersionCode
 *  - single signing certificate matching the pinned release fingerprint
 *  - APK is parseable as an Android package
 */
object ApkSignatureVerifier {
    fun verify(
        context: Context,
        apkFile: File,
        expectedVersionName: String,
        pinnedCertificateSha256Hexes: Set<String> =
            UpdateConfig.pinnedReleaseCertificateSha256,
    ): VerificationResult {
        if (!apkFile.isFile) {
            return VerificationResult.Invalid("Downloaded APK file is missing")
        }

        val packageManager = context.packageManager
        val installedInfo = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(context.packageName, 0)
            }
        } catch (e: Exception) {
            return VerificationResult.Invalid("Unable to read installed app package information")
        } ?: return VerificationResult.Invalid("Unable to read installed app package information")

        val archiveInfo = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.PackageInfoFlags.of(
                        PackageManager.GET_SIGNING_CERTIFICATES.toLong()
                    ),
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.GET_SIGNING_CERTIFICATES,
                )
            }
        } catch (e: Exception) {
            return VerificationResult.Invalid("Unable to parse APK package information")
        } ?: return VerificationResult.Invalid("Downloaded file is not a valid Android APK")

        if (archiveInfo.packageName != context.packageName) {
            return VerificationResult.Invalid("Update APK package name does not match this app")
        }
        if (archiveInfo.versionName != expectedVersionName) {
            return VerificationResult.Invalid("Update APK version does not match release metadata")
        }
        when (
            val versionCodeResult = UpdateVerifier.verifyVersionCode(
                installedLongVersionCode = installedInfo.longVersionCode,
                candidateLongVersionCode = archiveInfo.longVersionCode,
            )
        ) {
            VerificationResult.Valid -> Unit
            is VerificationResult.Invalid -> return versionCodeResult
        }

        val signingInfo = archiveInfo.signingInfo
            ?: return VerificationResult.Invalid("Update APK has no signing information")
        val signers = try {
            signingInfo.apkContentsSigners
        } catch (e: Exception) {
            return VerificationResult.Invalid("Unable to read APK signing certificate")
        }
        if (signers == null || signers.isEmpty()) {
            return VerificationResult.Invalid("Update APK has no signing certificate")
        }

        val fingerprints = signers.map { signature ->
            Checksum.sha256Hex(signature.toByteArray())
        }
        return UpdateVerifier.verifySignerCertificates(
            signerCertificateSha256Hexes = fingerprints,
            pinnedCertificateSha256Hexes = pinnedCertificateSha256Hexes,
        )
    }
}
