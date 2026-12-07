package com.wdtt.client

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.pm.PackageInfoCompat
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile

internal class UpdateApkVerifier(context: Context) {
    private val packageManager = context.packageManager
    private val packageName = context.packageName

    fun verify(
        apkFile: File,
        snapshot: AppUpdateDownloadSnapshot,
    ): VerificationResult {
        if (!apkFile.exists() || !apkFile.isFile || apkFile.length() <= 0L) {
            return VerificationResult.Failure("Не удалось проверить обновление: файл APK пуст или отсутствует")
        }
        val actualSha256 = try {
            sha256(apkFile)
        } catch (error: Exception) {
            Log.e(LOG_TAG, "Failed to calculate SHA-256", error)
            return VerificationResult.Failure("Не удалось проверить SHA-256 загруженного APK")
        }

        if (snapshot.updateManifestUrl.isNotBlank() && snapshot.expectedSha256.isBlank()) {
            return VerificationResult.Failure("Не удалось проверить обновление: в update.json отсутствует SHA-256")
        }
        if (snapshot.expectedSha256.isNotBlank() &&
            !actualSha256.equals(snapshot.expectedSha256, ignoreCase = true)
        ) {
            Log.w(LOG_TAG, "Update SHA verification failed: version=${snapshot.versionTag}")
            return VerificationResult.Failure("Не удалось проверить обновление. Файл поврежден или отличается от опубликованной версии.")
        }
        Log.i(LOG_TAG, "Update SHA verification passed: version=${snapshot.versionTag}, size=${apkFile.length()}")

        val archiveInfo = readArchivePackageInfo(apkFile)
            ?: return VerificationResult.Failure("Загруженный файл не распознан как корректный APK")
        if (archiveInfo.packageName != packageName) {
            return VerificationResult.Failure("Загруженный APK принадлежит другому приложению")
        }
        Log.i(LOG_TAG, "Update package verification passed: package=${archiveInfo.packageName}")

        if (!hasUniversalNativeLibraries(apkFile)) {
            return VerificationResult.Failure("APK не является универсальной production-сборкой")
        }

        when (val certificateCheck = checkSigningCertificate(apkFile)) {
            CertificateCheck.Success -> Unit
            is CertificateCheck.Failure -> {
                Log.w(LOG_TAG, "Update certificate verification failed: remote=${certificateCheck.remoteSha256}, installed=${certificateCheck.installedSha256}")
                return VerificationResult.Failure(certificateCheck.message)
            }
        }
        Log.i(LOG_TAG, "Update certificate verification passed: version=${snapshot.versionTag}")

        val installedInfo = readInstalledPackageInfo()
            ?: return VerificationResult.Failure("Не удалось определить установленную версию")
        val downloadedVersionCode = PackageInfoCompat.getLongVersionCode(archiveInfo)
        val installedVersionCode = PackageInfoCompat.getLongVersionCode(installedInfo)
        if (snapshot.versionCode >= 0L && downloadedVersionCode != snapshot.versionCode) {
            return VerificationResult.Failure("Версия APK не совпадает с update.json")
        }
        if (downloadedVersionCode <= installedVersionCode) {
            return VerificationResult.Failure("Скачанная версия не новее установленной")
        }

        return VerificationResult.Success(actualSha256)
    }

    /** Проверяет подпись APK через PackageManager (v2/v3 на API 28+). */
    private fun checkSigningCertificate(apkFile: File): CertificateCheck {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val archive = packageManager.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.GET_SIGNING_CERTIFICATES
                ) ?: return@runCatching CertificateCheck.Failure("Не удалось прочитать сертификат APK", null, null)
                val installed = packageManager.getPackageInfo(
                    packageName,
                    PackageManager.GET_SIGNING_CERTIFICATES
                )
                val remoteInfo = archive.signingInfo ?: return@runCatching CertificateCheck.Failure("Не удалось прочитать сертификат APK", null, null)
                val installedInfo = installed.signingInfo ?: return@runCatching CertificateCheck.Failure("Не удалось прочитать сертификат установленного приложения", null, null)
                val remoteSignatures = if (remoteInfo.hasMultipleSigners()) {
                    remoteInfo.apkContentsSigners
                } else {
                    remoteInfo.signingCertificateHistory
                }
                val installedSignatures = if (installedInfo.hasMultipleSigners()) {
                    installedInfo.apkContentsSigners
                } else {
                    installedInfo.signingCertificateHistory
                }
                val remoteDigests = remoteSignatures.map { certificateSha256(it.toByteArray()) }
                val installedDigests = installedSignatures.map { certificateSha256(it.toByteArray()) }
                val remoteSha = remoteDigests.firstOrNull { it == PRODUCTION_CERTIFICATE_SHA256.lowercase() }
                    ?: remoteDigests.firstOrNull()
                val installedSha = installedDigests.firstOrNull { it == PRODUCTION_CERTIFICATE_SHA256.lowercase() }
                    ?: installedDigests.firstOrNull()
                if (!remoteDigests.contains(PRODUCTION_CERTIFICATE_SHA256.lowercase())) {
                    CertificateCheck.Failure("Сертификат APK не является production-сертификатом", remoteSha, installedSha)
                } else if (!installedDigests.contains(PRODUCTION_CERTIFICATE_SHA256.lowercase())) {
                    CertificateCheck.Failure("Текущая версия приложения подписана другим сертификатом. Установите production-сборку перед OTA-обновлением.", remoteSha, installedSha)
                } else CertificateCheck.Success
            } else {
                @Suppress("DEPRECATION")
                val archive = packageManager.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.GET_SIGNATURES
                ) ?: return@runCatching CertificateCheck.Failure("Не удалось прочитать сертификат APK", null, null)
                @Suppress("DEPRECATION")
                val installed = packageManager.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
                @Suppress("DEPRECATION")
                val remoteDigests = archive.signatures.orEmpty().map { certificateSha256(it.toByteArray()) }
                val installedDigests = installed.signatures.orEmpty().map { certificateSha256(it.toByteArray()) }
                val remoteSha = remoteDigests.firstOrNull { it == PRODUCTION_CERTIFICATE_SHA256.lowercase() } ?: remoteDigests.firstOrNull()
                val installedSha = installedDigests.firstOrNull { it == PRODUCTION_CERTIFICATE_SHA256.lowercase() } ?: installedDigests.firstOrNull()
                if (!remoteDigests.contains(PRODUCTION_CERTIFICATE_SHA256.lowercase())) CertificateCheck.Failure("Сертификат APK не является production-сертификатом", remoteSha, installedSha)
                else if (!installedDigests.contains(PRODUCTION_CERTIFICATE_SHA256.lowercase())) CertificateCheck.Failure("Текущая версия приложения подписана другим сертификатом. Установите production-сборку перед OTA-обновлением.", remoteSha, installedSha)
                else CertificateCheck.Success
            }
        }.getOrElse { CertificateCheck.Failure("Не удалось проверить сертификат подписи APK", null, null) }
    }

    private sealed interface CertificateCheck {
        data object Success : CertificateCheck
        data class Failure(val message: String, val remoteSha256: String?, val installedSha256: String?) : CertificateCheck
    }

    private fun certificateSha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun hasUniversalNativeLibraries(apkFile: File): Boolean = runCatching {
        ZipFile(apkFile).use { zip ->
            val required = listOf("arm64-v8a", "armeabi-v7a", "x86_64")
            required.all { abi -> zip.entries().asSequence().any { entry -> entry.name.startsWith("lib/$abi/") && entry.name.endsWith(".so") } }
        }
    }.getOrDefault(false)

    private fun readArchivePackageInfo(apkFile: File): PackageInfo? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.getPackageArchiveInfo(
                apkFile.absolutePath,
                PackageManager.PackageInfoFlags.of(0L)
            )
        } else {
            @Suppress("DEPRECATION")
            packageManager.getPackageArchiveInfo(apkFile.absolutePath, 0)
        }
    }

    private fun readInstalledPackageInfo(): PackageInfo? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(packageName, 0)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    sealed interface VerificationResult {
        data class Success(val sha256: String) : VerificationResult
        data class Failure(val message: String) : VerificationResult
    }

    private companion object {
        const val LOG_TAG = "HopletUpdate"
    }
}
