package tv.cleanyour.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import tv.cleanyour.ui.design.component.PrimaryButton
import tv.cleanyour.ui.design.component.SecondaryButton
import tv.cleanyour.ui.design.component.TertiaryButton
import tv.cleanyour.ui.design.theme.CytTheme

data class ReleaseInfo(
    val version: String,
    val tagName: String,
    val releaseNotes: String,
    val apkUrl: String,
    val apkName: String,
    val apkSizeBytes: Long,
    val sha256Url: String?,
    val htmlUrl: String,
)

sealed interface UpdateCheckOutcome {
    data class UpdateAvailable(val release: ReleaseInfo) : UpdateCheckOutcome
    data class UpToDate(val currentVersion: String, val latestVersion: String) : UpdateCheckOutcome
    data class Error(val message: String) : UpdateCheckOutcome
}

sealed interface InstallLaunchResult {
    data object Launched : InstallLaunchResult
    data object NeedsUnknownSourcesPermission : InstallLaunchResult
    data class Failed(val message: String) : InstallLaunchResult
}

sealed interface InAppUpdateUiState {
    data object Hidden : InAppUpdateUiState
    data object Checking : InAppUpdateUiState
    data class Available(
        val release: ReleaseInfo,
        val downloadedApk: File? = null,
        val needsInstallPermission: Boolean = false,
        val errorMessage: String? = null,
    ) : InAppUpdateUiState
    data class Downloading(
        val release: ReleaseInfo,
        val progress: Float,
        val downloadedBytes: Long,
        val totalBytes: Long,
        val verifying: Boolean = false,
    ) : InAppUpdateUiState
    data class UpToDate(val currentVersion: String) : InAppUpdateUiState
    data class Failed(val message: String) : InAppUpdateUiState
}

object InAppUpdater {
    const val LATEST_RELEASE_API = "https://api.github.com/repos/microponky-lgtm/Android-TV-Cleaner-App/releases/latest"
    const val RELEASES_PAGE_URL = "https://github.com/microponky-lgtm/Android-TV-Cleaner-App/releases"

    private const val PREFS_NAME = "in_app_updater_prefs"
    private const val KEY_LAST_AUTO_CHECK_MS = "last_auto_check_ms"
    private const val KEY_SKIPPED_VERSION = "skipped_version"
    private const val AUTO_CHECK_INTERVAL_MS = 6L * 60L * 60L * 1000L
    private const val USER_AGENT = "MyTVCleaner"
    private const val CONNECT_TIMEOUT_MS = 12_000
    private const val READ_TIMEOUT_MS = 25_000
    private const val MAX_REDIRECTS = 5

    private val SHA256_HEX_RE = Regex("\\b[0-9a-fA-F]{64}\\b")
    private val SAFE_VERSION_RE = Regex("[^A-Za-z0-9._-]")

    fun isReleaseUrl(url: String): Boolean =
        url.contains("Android-TV-Cleaner-App/releases", ignoreCase = true) ||
            url.contains("cleanyourtv-app/releases", ignoreCase = true)

    fun currentVersionName(): String = BuildConfig.VERSION_NAME

    fun shouldRunAutoCheck(context: Context, nowMs: Long = System.currentTimeMillis()): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val last = prefs.getLong(KEY_LAST_AUTO_CHECK_MS, 0L)
        return last == 0L || (nowMs - last) >= AUTO_CHECK_INTERVAL_MS
    }

    fun markAutoChecked(context: Context, nowMs: Long = System.currentTimeMillis()) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_AUTO_CHECK_MS, nowMs)
            .apply()
    }

    fun isVersionSkipped(context: Context, version: String): Boolean {
        val skipped = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SKIPPED_VERSION, null)
        return skipped != null && skipped.equals(version.trim().removePrefix("v").removePrefix("V"), ignoreCase = true)
    }

    fun skipVersion(context: Context, version: String) {
        val normalized = version.trim().removePrefix("v").removePrefix("V")
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SKIPPED_VERSION, normalized)
            .apply()
    }

    fun clearSkippedVersion(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_SKIPPED_VERSION)
            .apply()
    }

    fun isNewerVersion(remote: String, local: String): Boolean {
        val rClean = remote.trim().removePrefix("v").removePrefix("V")
        val lClean = local.trim().removePrefix("v").removePrefix("V")
        if (rClean.isEmpty() || lClean.isEmpty() || rClean == lClean) return false

        val rCore = rClean.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val lCore = lClean.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(rCore.size, lCore.size)
        for (i in 0 until maxLen) {
            val rPart = rCore.getOrElse(i) { 0 }
            val lPart = lCore.getOrElse(i) { 0 }
            if (rPart != lPart) return rPart > lPart
        }
        // Same numeric core: a stable release is newer than a pre-release build.
        val rPre = '-' in rClean
        val lPre = '-' in lClean
        return !rPre && lPre
    }

    suspend fun checkLatestRelease(
        localVersion: String = currentVersionName(),
    ): UpdateCheckOutcome = withContext(Dispatchers.IO) {
        try {
            val body = fetchText(LATEST_RELEASE_API, accept = "application/vnd.github+json")
            val json = JSONObject(body)
            val tagName = json.optString("tag_name", "").trim()
            val remoteVersion = tagName.removePrefix("v").removePrefix("V").trim()
            if (remoteVersion.isEmpty()) {
                return@withContext UpdateCheckOutcome.Error("GitHub release metadata had no version tag.")
            }
            if (!isNewerVersion(remoteVersion, localVersion)) {
                return@withContext UpdateCheckOutcome.UpToDate(
                    currentVersion = localVersion,
                    latestVersion = remoteVersion,
                )
            }

            val notes = json.optString("body", "").trim().ifEmpty { "Bug fixes and improvements." }
            val htmlUrl = json.optString("html_url", RELEASES_PAGE_URL).ifBlank { RELEASES_PAGE_URL }
            val assets = json.optJSONArray("assets") ?: JSONArray()

            var apkUrl: String? = null
            var apkName: String? = null
            var apkSize = -1L
            var sha256Url: String? = null

            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name", "").trim()
                val downloadUrl = asset.optString("browser_download_url", "").trim()
                if (name.isEmpty() || downloadUrl.isEmpty()) continue
                if (apkUrl == null && name.endsWith(".apk", ignoreCase = true)) {
                    apkUrl = downloadUrl
                    apkName = name
                    apkSize = asset.optLong("size", -1L)
                } else if (sha256Url == null && name.endsWith(".sha256", ignoreCase = true)) {
                    sha256Url = downloadUrl
                }
            }

            if (apkUrl == null || apkName == null) {
                return@withContext UpdateCheckOutcome.Error("Release v$remoteVersion has no APK attached yet.")
            }

            UpdateCheckOutcome.UpdateAvailable(
                ReleaseInfo(
                    version = remoteVersion,
                    tagName = tagName,
                    releaseNotes = notes,
                    apkUrl = apkUrl,
                    apkName = apkName,
                    apkSizeBytes = apkSize,
                    sha256Url = sha256Url,
                    htmlUrl = htmlUrl,
                ),
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            UpdateCheckOutcome.Error(t.message ?: "Could not reach GitHub releases.")
        }
    }

    suspend fun downloadAndVerifyApk(
        context: Context,
        release: ReleaseInfo,
        onProgress: (progress: Float, downloadedBytes: Long, totalBytes: Long, verifying: Boolean) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        val safeVer = release.version.replace(SAFE_VERSION_RE, "_")
        val targetFile = File(updatesDir, "MyTVCleaner-v$safeVer.apk")
        val partFile = File(updatesDir, "MyTVCleaner-v$safeVer.apk.part")

        try {
            updatesDir.listFiles()?.forEach { existing ->
                if (existing.name != targetFile.name) {
                    runCatching { existing.delete() }
                }
            }
            if (partFile.exists()) partFile.delete()

            val conn = openHttpsConnection(release.apkUrl, accept = "application/octet-stream")
            try {
                val contentLength = conn.contentLengthLong.takeIf { it > 0L } ?: release.apkSizeBytes
                val digest = MessageDigest.getInstance("SHA-256")
                var downloaded = 0L
                var lastEmitTime = 0L
                val buffer = ByteArray(16 * 1024)

                conn.inputStream.use { input ->
                    FileOutputStream(partFile).use { output ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            downloaded += read

                            val now = System.currentTimeMillis()
                            if (now - lastEmitTime >= 80L || (contentLength > 0L && downloaded >= contentLength)) {
                                lastEmitTime = now
                                val frac = if (contentLength > 0L) {
                                    (downloaded.toFloat() / contentLength.toFloat()).coerceIn(0f, 1f)
                                } else {
                                    0f
                                }
                                withContext(Dispatchers.Main) { onProgress(frac, downloaded, contentLength, false) }
                            }
                        }
                        output.flush()
                    }
                }

                if (downloaded <= 0L) {
                    throw IOException("Downloaded APK was empty.")
                }

                val actualSha256 = digest.digest().joinToString("") { "%02x".format(it) }

                if (release.sha256Url != null) {
                    withContext(Dispatchers.Main) { onProgress(1f, downloaded, if (contentLength > 0L) contentLength else downloaded, true) }
                    val checksumText = fetchText(release.sha256Url, accept = "text/plain")
                    val expectedSha256 = SHA256_HEX_RE.find(checksumText)?.value?.lowercase(Locale.US)
                        ?: throw IOException("Release SHA-256 checksum file was invalid.")
                    if (!actualSha256.equals(expectedSha256, ignoreCase = true)) {
                        partFile.delete()
                        throw IOException("SHA-256 checksum mismatch. Update aborted for your safety.")
                    }
                }

                if (targetFile.exists()) targetFile.delete()
                if (!partFile.renameTo(targetFile)) {
                    partFile.copyTo(targetFile, overwrite = true)
                    partFile.delete()
                }
                Result.success(targetFile)
            } finally {
                conn.disconnect()
            }
        } catch (ce: CancellationException) {
            runCatching { partFile.delete() }
            throw ce
        } catch (t: Throwable) {
            runCatching { partFile.delete() }
            Result.failure(t)
        }
    }

    fun installApk(context: Context, apkFile: File): InstallLaunchResult {
        if (!apkFile.exists() || apkFile.length() <= 0L) {
            return InstallLaunchResult.Failed("Downloaded APK file is missing. Tap Download & Install to retry.")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return runCatching {
                context.startActivity(settingsIntent)
                InstallLaunchResult.NeedsUnknownSourcesPermission
            }.getOrElse { t ->
                InstallLaunchResult.Failed("Could not open Install Unknown Apps settings: ${t.message ?: "error"}")
            }
        }

        return runCatching {
            val apkUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(installIntent)
            InstallLaunchResult.Launched
        }.getOrElse { t ->
            InstallLaunchResult.Failed("Could not launch Android package installer: ${t.message ?: "error"}")
        }
    }

    private fun fetchText(url: String, accept: String): String {
        val conn = openHttpsConnection(url, accept = accept)
        return try {
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun openHttpsConnection(startUrl: String, accept: String): HttpURLConnection {
        var currentUrl = startUrl
        repeat(MAX_REDIRECTS + 1) {
            val parsed = URL(currentUrl)
            if (!parsed.protocol.equals("https", ignoreCase = true)) {
                throw IOException("Blocked non-HTTPS update URL.")
            }
            val conn = (parsed.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = false
                setRequestProperty("Accept", accept)
                setRequestProperty("User-Agent", USER_AGENT)
            }
            val code = conn.responseCode
            if (code in 300..399) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    throw IOException("Redirect without Location header (HTTP $code).")
                }
                currentUrl = URL(parsed, location).toString()
            } else if (code in 200..299) {
                return conn
            } else {
                conn.disconnect()
                throw IOException("GitHub returned HTTP $code.")
            }
        }
        throw IOException("Too many redirects while contacting GitHub.")
    }
}

private val MARKDOWN_HEADING_RE = Regex("^#{1,6}\\s+")
private val MARKDOWN_BULLET_RE = Regex("^\\s*[-*]\\s+")
private val MARKDOWN_LINK_RE = Regex("\\[([^\\]]+)]\\([^)]+\\)")
private val VERIFICATION_FOOTER_RE = Regex("^(?:#{1,6}\\s*)?Verification\\b.*", RegexOption.IGNORE_CASE)
private val SHA256_LINE_RE = Regex("^(?:[-*]\\s*)?(?:\\*\\*)?SHA-256\\b.*", RegexOption.IGNORE_CASE)

fun formatReleaseNotes(raw: String): String {
    val normalized = raw.replace("\r\n", "\n").replace('\r', '\n')
    val out = mutableListOf<String>()
    var previousBlank = true

    for (rawLine in normalized.lineSequence()) {
        val trimmed = rawLine.trim()
        if (VERIFICATION_FOOTER_RE.matches(trimmed) || SHA256_LINE_RE.matches(trimmed)) {
            break
        }
        if (trimmed.isEmpty()) {
            if (!previousBlank && out.isNotEmpty()) {
                out.add("")
                previousBlank = true
            }
            continue
        }

        val line = trimmed
            .replace(MARKDOWN_HEADING_RE, "")
            .replace(MARKDOWN_BULLET_RE, "• ")
            .replace(MARKDOWN_LINK_RE, "$1")
            .replace("**", "")
            .replace("__", "")
            .replace("`", "")
            .trim()

        if (line.isNotEmpty()) {
            out.add(line)
            previousBlank = false
        }
    }

    while (out.isNotEmpty() && out.last().isEmpty()) {
        out.removeAt(out.lastIndex)
    }
    return out.joinToString("\n").ifBlank { "Bug fixes and improvements." }
}

private fun formatMegabytes(bytes: Long): String {
    if (bytes <= 0L) return "0.0 MB"
    return String.format(Locale.US, "%.1f MB", bytes.toDouble() / (1024.0 * 1024.0))
}

@Composable
fun InAppUpdateDialog(
    state: InAppUpdateUiState,
    onDownloadAndInstall: (ReleaseInfo, File?) -> Unit,
    onLater: () -> Unit,
    onSkipVersion: (String) -> Unit,
    onCancelDownload: () -> Unit,
    onRetryCheck: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (state is InAppUpdateUiState.Hidden) return
    val c = CytTheme.colors

    when (state) {
        InAppUpdateUiState.Hidden -> Unit

        InAppUpdateUiState.Checking -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                containerColor = c.surface2,
                titleContentColor = c.textPrimary,
                textContentColor = c.textSecondary,
                shape = CytTheme.shapes.large,
                title = { Text("Checking for Updates…", style = CytTheme.type.titleLarge) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            "Contacting GitHub releases for My TV Cleaner…",
                            style = CytTheme.type.bodyMedium,
                            color = c.textSecondary,
                        )
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = c.accent,
                            trackColor = c.surface3,
                        )
                    }
                },
                confirmButton = {
                    SecondaryButton(text = "Cancel", onClick = onDismiss)
                },
            )
        }

        is InAppUpdateUiState.Available -> {
            val release = state.release
            val sizeLabel = if (release.apkSizeBytes > 0L) " · ${formatMegabytes(release.apkSizeBytes)}" else ""
            val verifiedLabel = if (release.sha256Url != null) " · SHA-256 verified" else ""

            AlertDialog(
                onDismissRequest = onLater,
                containerColor = c.surface2,
                titleContentColor = c.textPrimary,
                textContentColor = c.textSecondary,
                shape = CytTheme.shapes.large,
                title = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "Update Available · v${release.version}",
                            style = CytTheme.type.titleLarge,
                            color = c.textPrimary,
                        )
                        Text(
                            "Current v${InAppUpdater.currentVersionName()}$sizeLabel$verifiedLabel",
                            style = CytTheme.type.bodySmall,
                            color = c.accent,
                        )
                    }
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 72.dp, max = 220.dp)
                                .clip(CytTheme.shapes.small)
                                .background(c.surface1)
                                .border(1.dp, c.outline, CytTheme.shapes.small)
                                .padding(12.dp)
                                .verticalScroll(rememberScrollState()),
                        ) {
                            Text(
                                text = formatReleaseNotes(release.releaseNotes),
                                style = CytTheme.type.bodyMedium,
                                color = c.textPrimary,
                            )
                        }

                        if (state.needsInstallPermission) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(CytTheme.shapes.small)
                                    .background(c.warningContainer)
                                    .border(1.dp, c.warning, CytTheme.shapes.small)
                                    .padding(12.dp),
                            ) {
                                Text(
                                    text = "Enable \"Allow from this source\" for My TV Cleaner in Settings, then return here and tap Install Update.",
                                    style = CytTheme.type.bodySmall,
                                    color = c.onWarningContainer,
                                )
                            }
                        }

                        if (state.errorMessage != null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(CytTheme.shapes.small)
                                    .background(c.dangerContainer)
                                    .border(1.dp, c.danger, CytTheme.shapes.small)
                                    .padding(12.dp),
                            ) {
                                Text(
                                    text = state.errorMessage,
                                    style = CytTheme.type.bodySmall,
                                    color = c.onDangerContainer,
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        PrimaryButton(
                            text = if (state.downloadedApk != null) "Install Update" else "Download & Install",
                            onClick = { onDownloadAndInstall(release, state.downloadedApk) },
                            guardObscured = false,
                        )
                        SecondaryButton(
                            text = "Later",
                            onClick = onLater,
                        )
                        TertiaryButton(
                            text = "Skip v${release.version}",
                            onClick = { onSkipVersion(release.version) },
                            quiet = true,
                        )
                    }
                },
            )
        }

        is InAppUpdateUiState.Downloading -> {
            val pct = (state.progress * 100f).toInt().coerceIn(0, 100)
            val progressText = when {
                state.verifying -> "Verifying SHA-256 integrity…"
                state.totalBytes > 0L -> "${formatMegabytes(state.downloadedBytes)} / ${formatMegabytes(state.totalBytes)} ($pct%)"
                else -> "Downloaded ${formatMegabytes(state.downloadedBytes)}…"
            }

            AlertDialog(
                onDismissRequest = {},
                containerColor = c.surface2,
                titleContentColor = c.textPrimary,
                textContentColor = c.textSecondary,
                shape = CytTheme.shapes.large,
                title = {
                    Text(
                        "Downloading v${state.release.version}",
                        style = CytTheme.type.titleLarge,
                        color = c.textPrimary,
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (state.verifying || state.totalBytes <= 0L) {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth(),
                                color = c.accent,
                                trackColor = c.surface3,
                            )
                        } else {
                            LinearProgressIndicator(
                                progress = { state.progress.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth(),
                                color = c.accent,
                                trackColor = c.surface3,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = progressText,
                                style = CytTheme.type.bodySmall,
                                color = if (state.verifying) c.accent else c.textSecondary,
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                    }
                },
                confirmButton = {
                    SecondaryButton(
                        text = "Cancel",
                        onClick = onCancelDownload,
                    )
                },
            )
        }

        is InAppUpdateUiState.UpToDate -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                containerColor = c.surface2,
                titleContentColor = c.textPrimary,
                textContentColor = c.textSecondary,
                shape = CytTheme.shapes.large,
                title = { Text("You're Up to Date", style = CytTheme.type.titleLarge) },
                text = {
                    Text(
                        "My TV Cleaner v${state.currentVersion} is already the latest release.",
                        style = CytTheme.type.bodyMedium,
                        color = c.success,
                    )
                },
                confirmButton = {
                    PrimaryButton(text = "OK", onClick = onDismiss, guardObscured = false)
                },
            )
        }

        is InAppUpdateUiState.Failed -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                containerColor = c.surface2,
                titleContentColor = c.textPrimary,
                textContentColor = c.textSecondary,
                shape = CytTheme.shapes.large,
                title = { Text("Update Check Failed", style = CytTheme.type.titleLarge) },
                text = {
                    Text(
                        state.message,
                        style = CytTheme.type.bodyMedium,
                        color = c.danger,
                    )
                },
                confirmButton = {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PrimaryButton(text = "Retry", onClick = onRetryCheck, guardObscured = false)
                        SecondaryButton(text = "Close", onClick = onDismiss)
                    }
                },
            )
        }
    }
}
