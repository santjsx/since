package local.since

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import kotlin.math.roundToLong

// ---------------------------------------------------------------------------
// Pure JVM-testable SemVer, Asset Selector, Security & Parsing Helpers
// ---------------------------------------------------------------------------

data class SemVer(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val prerelease: List<String> = emptyList()
) : Comparable<SemVer> {
    override fun compareTo(other: SemVer): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        if (patch != other.patch) return patch.compareTo(other.patch)
        // Stable release > prerelease of same major.minor.patch
        if (prerelease.isEmpty() && other.prerelease.isNotEmpty()) return 1
        if (prerelease.isNotEmpty() && other.prerelease.isEmpty()) return -1
        val maxLen = maxOf(prerelease.size, other.prerelease.size)
        for (i in 0 until maxLen) {
            if (i >= prerelease.size) return -1
            if (i >= other.prerelease.size) return 1
            val a = prerelease[i]
            val b = other.prerelease[i]
            val ai = a.toIntOrNull()
            val bi = b.toIntOrNull()
            val cmp = when {
                ai != null && bi != null -> ai.compareTo(bi)
                ai != null -> -1 // numeric identifiers have lower precedence
                bi != null -> 1
                else -> a.compareTo(b)
            }
            if (cmp != 0) return cmp
        }
        return 0
    }

    override fun toString(): String {
        val base = "$major.$minor.$patch"
        return if (prerelease.isEmpty()) base else "$base-${prerelease.joinToString(".")}"
    }

    companion object {
        private val REGEX = Regex("^v?(\\d+)(?:\\.(\\d+))?(?:\\.(\\d+))?(?:-([0-9A-Za-z.-]+))?(?:\\+[0-9A-Za-z.-]+)?$", RegexOption.IGNORE_CASE)

        fun parse(raw: String): SemVer? {
            val match = REGEX.matchEntire(raw.trim()) ?: return null
            val maj = match.groupValues[1].toIntOrNull() ?: return null
            val min = match.groupValues[2].toIntOrNull() ?: 0
            val pat = match.groupValues[3].toIntOrNull() ?: 0
            val pre = match.groupValues[4].takeIf { it.isNotEmpty() }?.split(".") ?: emptyList()
            return SemVer(maj, min, pat, pre)
        }
    }
}

data class ReleaseAsset(
    val name: String,
    val downloadUrl: String,
    val size: Long
)

data class ReleaseInfo(
    val tagName: String,
    val version: SemVer,
    val publishedAt: String,
    val body: String,
    val isPrerelease: Boolean,
    val isForced: Boolean,
    val apkAsset: ReleaseAsset,
    val checksumAsset: ReleaseAsset?,
    val inlineSha256: String?
)

data class DownloadProgress(
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = 0L,
    val percent: Int = 0,
    val speedBytesPerSec: Long = 0L,
    val etaSeconds: Long = -1L
)

enum class OtaStatus {
    IDLE,
    CHECKING,
    UPDATE_AVAILABLE,
    UP_TO_DATE,
    DOWNLOADING,
    VERIFYING,
    PERMISSION_REQUIRED,
    READY_TO_INSTALL,
    ERROR
}

data class OtaState(
    val status: OtaStatus = OtaStatus.IDLE,
    val sheetVisible: Boolean = false,
    val manualCheck: Boolean = false,
    val release: ReleaseInfo? = null,
    val progress: DownloadProgress = DownloadProgress(),
    val verifiedFilePath: String? = null,
    val errorMessage: String? = null,
    val canRetryDownload: Boolean = false,
    val lastCheckedAt: Long = 0L
)

fun isAllowedGithubHttpsUrl(rawUrl: String): Boolean {
    return runCatching {
        val url = URL(rawUrl)
        url.protocol.equals("https", ignoreCase = true) &&
            url.userInfo == null &&
            (url.port == -1 || url.port == 443) &&
            url.host.lowercase(Locale.ROOT) in OtaConfig.ALLOWED_HOSTS
    }.getOrDefault(false)
}

fun isSafeAssetFileName(name: String): Boolean {
    if (name.isBlank() || name.length > 180) return false
    if (name == "." || name == ".." || name.contains("..")) return false
    if (name.contains('/') || name.contains('\\') || name.contains('\u0000')) return false
    return name.none { it.code < 0x20 || it.code == 0x7F }
}

fun selectBestApkAsset(assets: List<ReleaseAsset>, supportedAbis: Array<String>): ReleaseAsset? {
    val apks = assets.filter { it.name.lowercase(Locale.ROOT).endsWith(".apk") }
    if (apks.isEmpty()) return null
    for (abi in supportedAbis) {
        val token = abi.lowercase(Locale.ROOT)
        apks.firstOrNull { it.name.lowercase(Locale.ROOT).contains(token) }?.let { return it }
    }
    apks.firstOrNull { it.name.lowercase(Locale.ROOT).contains("universal") }?.let { return it }
    val knownAbis = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
    return apks.firstOrNull { apk ->
        val lower = apk.name.lowercase(Locale.ROOT)
        knownAbis.none { lower.contains(it) }
    } ?: apks.first()
}

fun findChecksumAsset(assets: List<ReleaseAsset>, apkName: String): ReleaseAsset? {
    val lowerApk = apkName.lowercase(Locale.ROOT)
    return assets.firstOrNull { it.name.equals("$apkName.sha256", ignoreCase = true) }
        ?: assets.firstOrNull { it.name.equals("checksums.txt", ignoreCase = true) }
        ?: assets.firstOrNull { it.name.equals("SHA256SUMS", ignoreCase = true) }
        ?: assets.firstOrNull {
            val l = it.name.lowercase(Locale.ROOT)
            l.contains("sha256") && l.contains(lowerApk.substringBeforeLast("."))
        }
}

private val SHA256_INLINE_REGEX = Regex("(?im)^\\s*SHA-?256\\s*[:=]\\s*([0-9a-fA-F]{64})\\s*$")
private val MIN_VERSION_REGEX = Regex("(?im)^\\s*min_supported_version\\s*:\\s*(v?\\d+(?:\\.\\d+){0,2}(?:-[0-9A-Za-z.-]+)?)\\s*$")

fun parseInlineSha256(body: String): String? =
    SHA256_INLINE_REGEX.find(body)?.groupValues?.get(1)?.lowercase(Locale.ROOT)

fun parseSha256FromChecksumFile(content: String, targetFileName: String): String? {
    val hexOnly = Regex("^[0-9a-fA-F]{64}$")
    val lines = content.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
    if (lines.size == 1 && hexOnly.matches(lines[0])) {
        return lines[0].lowercase(Locale.ROOT)
    }
    for (line in lines) {
        val parts = line.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (parts.size >= 2 && hexOnly.matches(parts[0])) {
            val listedName = parts[1].trimStart('*', '.', '/')
            if (listedName.equals(targetFileName, ignoreCase = true) ||
                listedName.substringAfterLast('/').equals(targetFileName, ignoreCase = true)
            ) {
                return parts[0].lowercase(Locale.ROOT)
            }
        }
    }
    return null
}

fun isForceUpdateRequired(body: String, currentVersion: SemVer): Boolean {
    if (body.contains("[FORCE_UPDATE]", ignoreCase = true)) return true
    val minTag = MIN_VERSION_REGEX.find(body)?.groupValues?.get(1) ?: return false
    val minVer = SemVer.parse(minTag) ?: return false
    return currentVersion < minVer
}

fun parseReleaseJson(
    json: JSONObject,
    currentVersion: SemVer,
    supportedAbis: Array<String>
): ReleaseInfo? {
    if (json.optBoolean("draft", false)) return null
    val tag = json.optString("tag_name", "").trim()
    val ver = SemVer.parse(tag) ?: return null
    if (ver <= currentVersion) return null

    val assetsArray = json.optJSONArray("assets") ?: JSONArray()
    val assets = buildList {
        for (i in 0 until assetsArray.length()) {
            val obj = assetsArray.optJSONObject(i) ?: continue
            val name = obj.optString("name", "")
            val url = obj.optString("browser_download_url", "")
            val size = obj.optLong("size", 0L)
            if (isSafeAssetFileName(name) && size >= 0L && isAllowedGithubHttpsUrl(url)) {
                add(ReleaseAsset(name, url, size))
            }
        }
    }
    val apk = selectBestApkAsset(assets, supportedAbis) ?: return null
    val body = json.optString("body", "")
    return ReleaseInfo(
        tagName = tag,
        version = ver,
        publishedAt = json.optString("published_at", "").take(10),
        body = body,
        isPrerelease = json.optBoolean("prerelease", false),
        isForced = isForceUpdateRequired(body, currentVersion),
        apkAsset = apk,
        checksumAsset = findChecksumAsset(assets, apk.name),
        inlineSha256 = parseInlineSha256(body)
    )
}

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    return when {
        mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
        kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
        else -> "$bytes B"
    }
}

fun formatSpeed(bytesPerSec: Long): String {
    if (bytesPerSec <= 0L) return "—"
    return "${formatBytes(bytesPerSec)}/s"
}

fun formatEta(seconds: Long): String = when {
    seconds < 0L -> "Estimating"
    seconds < 60L -> "${seconds}s left"
    else -> "${seconds / 60}m ${seconds % 60}s left"
}

// ---------------------------------------------------------------------------
// Singleton Native Android OTA Update Manager
// ---------------------------------------------------------------------------

class OtaUpdater private constructor(private val appContext: Context) {
    private val prefs = appContext.getSharedPreferences("ota_prefs", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(OtaState(lastCheckedAt = prefs.getLong(KEY_LAST_CHECK, 0L)))
    val state: StateFlow<OtaState> = _state.asStateFlow()

    private var activeJob: Job? = null
    @Volatile
    private var activeConnection: HttpURLConnection? = null
    private val activeOpId = java.util.concurrent.atomic.AtomicLong(0L)
    @Volatile
    private var checkingIsManual = false
    private var awaitingPermissionInstall = false

    val updatesDir: File
        get() = File(appContext.cacheDir, "updates").apply { if (!exists()) mkdirs() }

    var includePrerelease: Boolean
        get() = prefs.getBoolean(KEY_BETA, false)
        set(value) {
            prefs.edit().putBoolean(KEY_BETA, value).apply()
        }

    init {
        cleanupStaleFiles()
    }

    /** Removes orphaned .part downloads and previously installed APK files on startup. */
    fun cleanupStaleFiles() {
        runCatching {
            val dir = updatesDir
            dir.listFiles()?.forEach { file ->
                if (file.name.endsWith(".part") || file.name.endsWith(".apk")) {
                    file.delete()
                }
            }
        }
    }

    private fun isOnline(): Boolean {
        val cm = appContext.getSystemService(ConnectivityManager::class.java) ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun checkForUpdates(manual: Boolean = false) {
        val currentStatus = _state.value.status
        if (currentStatus == OtaStatus.CHECKING ||
            currentStatus == OtaStatus.DOWNLOADING ||
            currentStatus == OtaStatus.VERIFYING
        ) {
            if (manual) {
                if (currentStatus == OtaStatus.CHECKING) checkingIsManual = true
                _state.value = _state.value.copy(sheetVisible = true, manualCheck = true)
            }
            return
        }

        val nowMs = now()
        val lastCheck = prefs.getLong(KEY_LAST_CHECK, 0L)
        if (!manual && nowMs - lastCheck < OtaConfig.CHECK_COOLDOWN_MS) return
        if (!manual && !isOnline()) return

        if (manual && !isOnline()) {
            _state.value = _state.value.copy(
                status = OtaStatus.ERROR,
                sheetVisible = true,
                manualCheck = true,
                errorMessage = "No internet connection. Connect to Wi-Fi or mobile data and try again.",
                canRetryDownload = false
            )
            return
        }

        activeJob?.cancel()
        val opId = activeOpId.incrementAndGet()
        checkingIsManual = manual
        activeJob = scope.launch {
            _state.value = _state.value.copy(
                status = OtaStatus.CHECKING,
                sheetVisible = manual,
                manualCheck = manual,
                errorMessage = null,
                canRetryDownload = false
            )

            var localConn: HttpURLConnection? = null
            try {
                val includeBeta = includePrerelease
                val endpoint = if (includeBeta) {
                    "https://api.github.com/repos/${OtaConfig.GITHUB_OWNER}/${OtaConfig.GITHUB_REPO}/releases?per_page=10"
                } else {
                    "https://api.github.com/repos/${OtaConfig.GITHUB_OWNER}/${OtaConfig.GITHUB_REPO}/releases/latest"
                }

                val etagKey = if (includeBeta) KEY_ETAG_BETA else KEY_ETAG_STABLE
                val cachedEtag = prefs.getString(etagKey, null)
                val conn = openSafeConnection(endpoint, cachedEtag)
                localConn = conn
                if (activeOpId.get() == opId) activeConnection = conn

                val code = conn.responseCode
                val isManualNow = checkingIsManual
                if (code == HttpURLConnection.HTTP_NOT_MODIFIED) {
                    val checkTs = now()
                    prefs.edit().putLong(KEY_LAST_CHECK, checkTs).apply()
                    if (activeOpId.get() == opId) {
                        _state.value = _state.value.copy(
                            status = if (isManualNow) OtaStatus.UP_TO_DATE else OtaStatus.IDLE,
                            sheetVisible = isManualNow,
                            release = null,
                            lastCheckedAt = checkTs
                        )
                    }
                    return@launch
                }

                if (code == HttpURLConnection.HTTP_FORBIDDEN || code == 429) {
                    if (activeOpId.get() == opId) {
                        _state.value = _state.value.copy(
                            status = if (isManualNow) OtaStatus.ERROR else OtaStatus.IDLE,
                            sheetVisible = isManualNow,
                            errorMessage = "GitHub rate limit reached. Try again in a few minutes.",
                            canRetryDownload = false
                        )
                    }
                    return@launch
                }

                if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                    val checkTs = now()
                    prefs.edit().putLong(KEY_LAST_CHECK, checkTs).apply()
                    if (activeOpId.get() == opId) {
                        _state.value = _state.value.copy(
                            status = if (isManualNow) OtaStatus.UP_TO_DATE else OtaStatus.IDLE,
                            sheetVisible = isManualNow,
                            release = null,
                            lastCheckedAt = checkTs
                        )
                    }
                    return@launch
                }

                if (code !in 200..299) {
                    throw IllegalStateException("GitHub returned HTTP $code.")
                }

                val newEtag = conn.getHeaderField("ETag")
                val rawBody = conn.inputStream.use { readBoundedUtf8(it, maxBytes = 2L * 1024L * 1024L) }
                conn.disconnect()
                if (activeOpId.get() == opId) activeConnection = null
                localConn = null

                val currentVer = SemVer.parse(BuildConfig.VERSION_NAME) ?: SemVer(1, 0, 0)
                val abis = Build.SUPPORTED_ABIS ?: arrayOf("arm64-v8a")

                val bestRelease = if (includeBeta) {
                    val arr = JSONArray(rawBody)
                    buildList {
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            parseReleaseJson(obj, currentVer, abis)?.let { add(it) }
                        }
                    }.maxByOrNull { it.version }
                } else {
                    parseReleaseJson(JSONObject(rawBody), currentVer, abis)
                }

                val checkTs = now()
                prefs.edit().apply {
                    putLong(KEY_LAST_CHECK, checkTs)
                    if (!newEtag.isNullOrBlank()) putString(etagKey, newEtag)
                }.apply()

                if (activeOpId.get() != opId) return@launch
                val showManual = checkingIsManual

                if (bestRelease == null) {
                    _state.value = _state.value.copy(
                        status = if (showManual) OtaStatus.UP_TO_DATE else OtaStatus.IDLE,
                        sheetVisible = showManual,
                        lastCheckedAt = checkTs,
                        release = null
                    )
                    return@launch
                }

                val skipped = prefs.getString(KEY_SKIPPED_TAG, null)
                val snoozedUntil = prefs.getLong(KEY_SNOOZED_UNTIL, 0L)
                val suppressedByUser = !showManual && !bestRelease.isForced &&
                    (skipped == bestRelease.tagName || now() < snoozedUntil)

                if (suppressedByUser) {
                    _state.value = _state.value.copy(
                        status = OtaStatus.IDLE,
                        sheetVisible = false,
                        lastCheckedAt = checkTs
                    )
                } else {
                    _state.value = _state.value.copy(
                        status = OtaStatus.UPDATE_AVAILABLE,
                        sheetVisible = true,
                        release = bestRelease,
                        progress = DownloadProgress(totalBytes = bestRelease.apkAsset.size),
                        errorMessage = null,
                        lastCheckedAt = checkTs
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (activeOpId.get() == opId) {
                    val showManual = checkingIsManual
                    _state.value = _state.value.copy(
                        status = if (showManual) OtaStatus.ERROR else OtaStatus.IDLE,
                        sheetVisible = showManual,
                        errorMessage = if (showManual) {
                            e.message?.takeIf { it.isNotBlank() } ?: "Couldn’t check for updates right now."
                        } else null,
                        canRetryDownload = false
                    )
                }
            } finally {
                runCatching { localConn?.disconnect() }
                if (activeOpId.get() == opId) activeConnection = null
            }
        }
    }

    fun startDownload() {
        val release = _state.value.release ?: return
        val asset = release.apkAsset
        if (!isSafeAssetFileName(asset.name) || !asset.name.lowercase(Locale.ROOT).endsWith(".apk")) {
            failDownload("Blocked invalid installer filename.", retryable = false)
            return
        }
        if (!isAllowedGithubHttpsUrl(asset.downloadUrl)) {
            failDownload("Blocked untrusted download domain.", retryable = false)
            return
        }

        // Disk-space preflight: require at least 2x asset size
        val freeBytes = runCatching { StatFs(updatesDir.absolutePath).availableBytes }.getOrDefault(Long.MAX_VALUE)
        if (asset.size > 0 && freeBytes < asset.size * 2L) {
            failDownload("Not enough free storage. Free at least ${formatBytes(asset.size * 2L)} and retry.", retryable = false)
            return
        }

        activeJob?.cancel()
        val opId = activeOpId.incrementAndGet()
        activeJob = scope.launch {
            val partFile = File(updatesDir, "${asset.name}.part")
            val finalFile = File(updatesDir, asset.name)
            if (partFile.exists()) partFile.delete()
            if (finalFile.exists()) finalFile.delete()

            _state.value = _state.value.copy(
                status = OtaStatus.DOWNLOADING,
                sheetVisible = true,
                progress = DownloadProgress(totalBytes = asset.size),
                verifiedFilePath = null,
                errorMessage = null,
                canRetryDownload = false
            )

            var localConn: HttpURLConnection? = null
            var verified = false
            try {
                val conn = openConnectionWithSafeRedirects(asset.downloadUrl)
                localConn = conn
                if (activeOpId.get() == opId) activeConnection = conn
                val code = conn.responseCode
                if (code !in 200..299) {
                    throw IllegalStateException("Download failed with HTTP $code.")
                }

                val totalBytes = if (conn.contentLengthLong > 0L) conn.contentLengthLong else asset.size
                val buffer = ByteArray(16 * 1024)
                var downloaded = 0L
                val startTime = System.nanoTime()
                var lastEmit = 0L
                var lastPercent = -1

                conn.inputStream.use { input ->
                    FileOutputStream(partFile).use { output ->
                        while (isActive && activeOpId.get() == opId) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            downloaded += read

                            val elapsedMs = (System.nanoTime() - startTime) / 1_000_000L
                            val percent = if (totalBytes > 0L) ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100) else 0
                            if (elapsedMs - lastEmit >= OtaConfig.PROGRESS_INTERVAL_MS || percent != lastPercent) {
                                lastEmit = elapsedMs
                                lastPercent = percent
                                val speed = if (elapsedMs > 200L) ((downloaded * 1000.0) / elapsedMs).roundToLong() else 0L
                                val eta = if (speed > 0L && totalBytes > downloaded) (totalBytes - downloaded) / speed else -1L
                                if (activeOpId.get() == opId) {
                                    _state.value = _state.value.copy(
                                        progress = DownloadProgress(
                                            bytesDownloaded = downloaded,
                                            totalBytes = totalBytes,
                                            percent = percent,
                                            speedBytesPerSec = speed,
                                            etaSeconds = eta
                                        )
                                    )
                                }
                            }
                        }
                        output.flush()
                    }
                }
                conn.disconnect()
                localConn = null
                if (activeOpId.get() == opId) activeConnection = null

                if (!isActive || activeOpId.get() != opId) {
                    return@launch
                }

                // Transition to integrity verification
                _state.value = _state.value.copy(
                    status = OtaStatus.VERIFYING,
                    progress = DownloadProgress(
                        bytesDownloaded = downloaded,
                        totalBytes = totalBytes,
                        percent = 100
                    )
                )

                // Exact byte length verification
                if (asset.size > 0L && downloaded != asset.size) {
                    failDownload("Download size mismatch. The file may be incomplete.", retryable = true)
                    return@launch
                }

                // Resolve expected SHA-256 from release notes or companion checksum asset
                val expectedSha256 = release.inlineSha256 ?: release.checksumAsset?.let { sumAsset ->
                    fetchChecksum(sumAsset, asset.name)
                }

                if (expectedSha256 != null) {
                    val actualSha256 = computeFileSha256(partFile)
                    if (!actualSha256.equals(expectedSha256, ignoreCase = true)) {
                        failDownload("Security check failed (SHA-256 mismatch). Corrupted file deleted.", retryable = true)
                        return@launch
                    }
                } else if (OtaConfig.REQUIRE_CHECKSUM) {
                    failDownload("Missing SHA-256 checksum on this release. Install blocked for safety.", retryable = false)
                    return@launch
                }

                if (!isActive || activeOpId.get() != opId) return@launch

                if (!partFile.renameTo(finalFile)) {
                    partFile.copyTo(finalFile, overwrite = true)
                    partFile.delete()
                }
                verified = true

                _state.value = _state.value.copy(
                    verifiedFilePath = finalFile.absolutePath,
                    errorMessage = null
                )

                withContext(Dispatchers.Main) {
                    if (activeOpId.get() == opId) attemptInstall()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (activeOpId.get() == opId) {
                    failDownload(
                        e.message?.takeIf { it.isNotBlank() } ?: "Download interrupted. Check your connection and retry.",
                        retryable = true
                    )
                }
            } finally {
                if (activeOpId.get() == opId) {
                    if (!verified) {
                        runCatching { partFile.delete() }
                        runCatching { finalFile.delete() }
                    }
                    activeConnection = null
                }
                runCatching { localConn?.disconnect() }
            }
        }
    }

    fun cancelDownload() {
        activeOpId.incrementAndGet()
        activeJob?.cancel()
        activeJob = null
        val conn = activeConnection
        activeConnection = null
        runCatching { conn?.disconnect() }
        val release = _state.value.release
        if (release != null) {
            runCatching {
                if (isSafeAssetFileName(release.apkAsset.name)) {
                    File(updatesDir, "${release.apkAsset.name}.part").delete()
                }
            }
            _state.value = _state.value.copy(
                status = OtaStatus.UPDATE_AVAILABLE,
                progress = DownloadProgress(totalBytes = release.apkAsset.size),
                errorMessage = null
            )
        } else {
            dismiss()
        }
    }

    fun attemptInstall() {
        val path = _state.value.verifiedFilePath ?: return
        val file = File(path)
        if (!file.exists()) {
            failDownload("Verified installer file is missing. Download again.", retryable = true)
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !appContext.packageManager.canRequestPackageInstalls()) {
            awaitingPermissionInstall = true
            _state.value = _state.value.copy(
                status = OtaStatus.PERMISSION_REQUIRED,
                sheetVisible = true,
                errorMessage = null
            )
            return
        }

        awaitingPermissionInstall = false
        _state.value = _state.value.copy(
            status = OtaStatus.READY_TO_INSTALL,
            sheetVisible = true,
            errorMessage = null
        )

        runCatching {
            val contentUri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                file
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            appContext.startActivity(intent)
        }.onFailure {
            failDownload("Couldn’t open Android Package Installer. Check install permissions.", retryable = false)
        }
    }

    fun openInstallPermissionSettings() {
        awaitingPermissionInstall = true
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
            data = Uri.parse("package:${appContext.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { appContext.startActivity(intent) }
    }

    /** Automatically resumes installation when the user returns from granting Unknown Sources permission. */
    fun onHostResume() {
        if (awaitingPermissionInstall &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            appContext.packageManager.canRequestPackageInstalls()
        ) {
            awaitingPermissionInstall = false
            attemptInstall()
        }
    }

    fun snoozeLater() {
        val release = _state.value.release
        if (release?.isForced == true) return
        prefs.edit().putLong(KEY_SNOOZED_UNTIL, now() + OtaConfig.LATER_SNOOZE_MS).apply()
        dismiss()
    }

    fun skipVersion() {
        val release = _state.value.release ?: return
        if (release.isForced) return
        prefs.edit().putString(KEY_SKIPPED_TAG, release.tagName).apply()
        dismiss()
    }

    fun dismiss() {
        val s = _state.value
        if (s.release?.isForced == true && s.status != OtaStatus.ERROR) return
        if (s.status == OtaStatus.DOWNLOADING || s.status == OtaStatus.VERIFYING) return
        _state.value = s.copy(sheetVisible = false)
    }

    private fun failDownload(message: String, retryable: Boolean) {
        _state.value = _state.value.copy(
            status = OtaStatus.ERROR,
            sheetVisible = true,
            errorMessage = message,
            canRetryDownload = retryable
        )
    }

    private fun openSafeConnection(urlStr: String, etag: String?): HttpURLConnection {
        require(isAllowedGithubHttpsUrl(urlStr)) { "Untrusted update URL blocked." }
        return (URL(urlStr).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = OtaConfig.CONNECT_TIMEOUT_MS
            readTimeout = OtaConfig.READ_TIMEOUT_MS
            requestMethod = "GET"
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("X-GitHub-Api-Version", OtaConfig.GITHUB_API_VERSION)
            setRequestProperty("User-Agent", "Since-Android/${BuildConfig.VERSION_NAME}")
            if (!etag.isNullOrBlank()) setRequestProperty("If-None-Match", etag)
        }
    }

    private fun openConnectionWithSafeRedirects(startUrl: String): HttpURLConnection {
        var currentUrl = startUrl
        repeat(OtaConfig.MAX_REDIRECTS + 1) {
            require(isAllowedGithubHttpsUrl(currentUrl)) { "Untrusted redirect host blocked." }
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = OtaConfig.CONNECT_TIMEOUT_MS
                readTimeout = OtaConfig.READ_TIMEOUT_MS
                requestMethod = "GET"
                setRequestProperty("User-Agent", "Since-Android/${BuildConfig.VERSION_NAME}")
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                require(!location.isNullOrBlank()) { "Redirect missing Location header." }
                currentUrl = URL(URL(currentUrl), location).toString()
            } else {
                return conn
            }
        }
        error("Too many redirects while downloading update.")
    }

    private fun fetchChecksum(sumAsset: ReleaseAsset, apkName: String): String? {
        var conn: HttpURLConnection? = null
        return runCatching {
            conn = openConnectionWithSafeRedirects(sumAsset.downloadUrl)
            val code = conn!!.responseCode
            if (code !in 200..299) return@runCatching null
            val content = conn!!.inputStream.use { readBoundedUtf8(it, maxBytes = 64L * 1024L) }
            parseSha256FromChecksumFile(content, apkName)
        }.getOrNull().also {
            runCatching { conn?.disconnect() }
        }
    }

    private fun computeFileSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(16 * 1024)
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val KEY_LAST_CHECK = "last_check_ms"
        private const val KEY_ETAG_STABLE = "etag_stable"
        private const val KEY_ETAG_BETA = "etag_beta"
        private const val KEY_SKIPPED_TAG = "skipped_tag"
        private const val KEY_SNOOZED_UNTIL = "snoozed_until"
        private const val KEY_BETA = "include_beta"

        @Volatile
        private var instance: OtaUpdater? = null

        fun get(context: Context): OtaUpdater =
            instance ?: synchronized(this) {
                instance ?: OtaUpdater(context.applicationContext).also { instance = it }
            }
    }
}
