package com.example.util

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.example.data.remote.GitHubReleasesApi
import java.io.File
import java.security.MessageDigest

sealed interface ApkInstallCheckResult {
    data object Compatible : ApkInstallCheckResult
    data class SignatureMismatch(
        val installedKeyShort: String,
        val apkKeyShort: String
    ) : ApkInstallCheckResult

    data class VersionDowngrade(
        val installedVersionCode: Long,
        val apkVersionCode: Long
    ) : ApkInstallCheckResult

    data class PackageMismatch(
        val expectedPackage: String,
        val actualPackage: String
    ) : ApkInstallCheckResult

    data object InvalidApk : ApkInstallCheckResult
}

object ApkInstallHelper {

    fun canRequestPackageInstalls(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(true)
        } else {
            true
        }
    }

    fun openUnknownAppSourcesSettings(context: Context): Boolean {
        return runCatching {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                )
            } else {
                Intent(Settings.ACTION_SECURITY_SETTINGS)
            }.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    @Suppress("DEPRECATION")
    fun verifyApkCompatibility(context: Context, apkFile: File): ApkInstallCheckResult {
        if (!apkFile.exists() || apkFile.length() < 1024L) {
            return ApkInstallCheckResult.InvalidApk
        }
        return runCatching {
            val pm = context.packageManager
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                PackageManager.GET_SIGNATURES
            }

            val archiveInfo: PackageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.PackageInfoFlags.of(flags.toLong())
                )
            } else {
                pm.getPackageArchiveInfo(apkFile.absolutePath, flags)
            } ?: return ApkInstallCheckResult.InvalidApk

            if (archiveInfo.packageName != context.packageName) {
                return ApkInstallCheckResult.PackageMismatch(
                    expectedPackage = context.packageName,
                    actualPackage = archiveInfo.packageName.orEmpty()
                )
            }

            val installedInfo: PackageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(flags.toLong())
                )
            } else {
                pm.getPackageInfo(context.packageName, flags)
            }

            val installedCode = PackageInfoCompat.getLongVersionCode(installedInfo)
            val apkCode = PackageInfoCompat.getLongVersionCode(archiveInfo)
            if (apkCode < installedCode) {
                return ApkInstallCheckResult.VersionDowngrade(
                    installedVersionCode = installedCode,
                    apkVersionCode = apkCode
                )
            }

            val installedDigests = extractSigningSha256Digests(installedInfo)
            val apkDigests = extractSigningSha256Digests(archiveInfo)
            if (installedDigests.isNotEmpty() && apkDigests.isNotEmpty()) {
                val sharesSigner = installedDigests.any { it in apkDigests }
                if (!sharesSigner) {
                    return ApkInstallCheckResult.SignatureMismatch(
                        installedKeyShort = formatShortFingerprint(installedDigests.first()),
                        apkKeyShort = formatShortFingerprint(apkDigests.first())
                    )
                }
            }

            ApkInstallCheckResult.Compatible
        }.getOrDefault(ApkInstallCheckResult.Compatible)
    }

    @Suppress("DEPRECATION")
    private fun extractSigningSha256Digests(pkgInfo: PackageInfo): Set<String> {
        val rawSignatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = pkgInfo.signingInfo
            when {
                signingInfo == null -> emptyList()
                signingInfo.hasMultipleSigners() -> signingInfo.apkContentsSigners?.toList().orEmpty()
                else -> signingInfo.signingCertificateHistory?.toList().orEmpty()
            }
        } else {
            pkgInfo.signatures?.toList().orEmpty()
        }

        val digest = MessageDigest.getInstance("SHA-256")
        return rawSignatures.mapNotNull { sig ->
            runCatching {
                digest.digest(sig.toByteArray()).joinToString("") { byte ->
                    "%02X".format(byte)
                }
            }.getOrNull()
        }.toSet()
    }

    private fun formatShortFingerprint(hex: String): String {
        val clean = hex.take(8)
        return if (clean.length >= 8) "${clean.substring(0, 4)}:${clean.substring(4, 8)}" else clean
    }

    fun launchApkInstaller(context: Context, apkFile: File): Boolean {
        if (!apkFile.exists()) return false
        return runCatching {
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(installIntent)
            true
        }.getOrDefault(false)
    }

    fun openReleaseInBrowser(context: Context, url: String?): Boolean {
        val target = url?.takeIf { it.isNotBlank() } ?: GitHubReleasesApi.RELEASES_PAGE_URL
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(target)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
